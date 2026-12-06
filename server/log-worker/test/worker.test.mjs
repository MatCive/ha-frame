// Prove del Worker con un bucket R2 finto: node --test server/log-worker/test
import test from 'node:test';
import assert from 'node:assert/strict';
import { gzipSync } from 'node:zlib';
import worker, { newCode, validCode, cleanup } from '../src/index.js';

class FakeR2 {
  constructor() { this.m = new Map(); }
  async put(key, body, opts) { this.m.set(key, { body: new Uint8Array(body), uploaded: new Date(), customMetadata: opts?.customMetadata || {} }); }
  async head(key) { return this.m.has(key) ? { key } : null; }
  async get(key) {
    const o = this.m.get(key); if (!o) return null;
    return { body: new Blob([o.body]).stream() };
  }
  async list({ prefix }) {
    const objects = [...this.m].filter(([k]) => k.startsWith(prefix))
      .map(([key, o]) => ({ key, size: o.body.length, uploaded: o.uploaded, customMetadata: o.customMetadata }));
    return { objects, truncated: false };
  }
  async delete(keys) { for (const k of [].concat(keys)) this.m.delete(k); }
}

function env(extra = {}) {
  let n = 0;
  return { LOGS: new FakeR2(), ADMIN_TOKEN: 'secret-token', RETENTION_DAYS: '30', MAX_BYTES: '1000',
    UPLOAD_LIMIT: { limit: async () => ({ success: ++n <= 3 }) }, ...extra };
}
const req = (path, init) => new Request('https://w.example' + path, init);
const auth = { Authorization: 'Bearer secret-token' };

test('codes', () => {
  for (let i = 0; i < 200; i++) assert.ok(validCode(newCode()));
  assert.ok(!validCode('ABCD-0123'));
  assert.ok(!validCode('../x'));
});

test('upload, read, list, delete', async () => {
  const e = env();
  const text = 'HA Frame 0.11.0\nriga di prova àè\n';
  const r = await worker.fetch(req('/upload', { method: 'POST', body: gzipSync(text), headers: { 'X-HAFrame-Version': '0.11.0 (18)<script>' } }), e);
  assert.equal(r.status, 200);
  const { code } = await r.json();
  assert.ok(validCode(code));
  assert.equal([...e.LOGS.m.values()][0].customMetadata.version, '0.11.0 (18)script');

  assert.equal((await worker.fetch(req('/logs/' + code), e)).status, 401);
  assert.equal((await worker.fetch(req('/logs/' + code, { headers: { Authorization: 'Bearer wrong' } }), e)).status, 401);
  const got = await worker.fetch(req('/logs/' + code.toLowerCase(), { headers: auth }), e);
  assert.equal(got.status, 200);
  assert.equal(await got.text(), text);

  const l = await (await worker.fetch(req('/logs', { headers: auth }), e)).json();
  assert.equal(l.logs.length, 1);
  assert.equal(l.logs[0].code, code);
  assert.equal(l.logs[0].reason, 'manual');

  assert.equal((await worker.fetch(req('/logs/' + code, { method: 'DELETE', headers: auth }), e)).status, 200);
  assert.equal((await worker.fetch(req('/logs/' + code, { headers: auth }), e)).status, 404);
});

test('rejects bad uploads and too many', async () => {
  const e = env();
  // il limite (3 nel finto) conta anche i caricamenti rifiutati
  assert.equal((await worker.fetch(req('/upload', { method: 'POST', body: 'not gzip' }), e)).status, 415);
  assert.equal((await worker.fetch(req('/upload', { method: 'POST', body: new Uint8Array(2000) }), e)).status, 413);
  assert.equal((await worker.fetch(req('/upload', { method: 'POST', body: gzipSync('x') }), e)).status, 200);
  assert.equal((await worker.fetch(req('/upload', { method: 'POST', body: gzipSync('x') }), e)).status, 429);
  assert.equal(e.LOGS.m.size, 1);
});

test('crash uploads are marked', async () => {
  const e = env();
  await worker.fetch(req('/upload', { method: 'POST', body: gzipSync('x'), headers: { 'X-HAFrame-Reason': 'crash' } }), e);
  await worker.fetch(req('/upload', { method: 'POST', body: gzipSync('y'), headers: { 'X-HAFrame-Reason': '<bad>' } }), e);
  const reasons = [...e.LOGS.m.values()].map(o => o.customMetadata.reason).sort();
  assert.deepEqual(reasons, ['crash', 'manual']);
});

test('no admin token configured = no access', async () => {
  const e = env({ ADMIN_TOKEN: '' });
  assert.equal((await worker.fetch(req('/logs', { headers: { Authorization: 'Bearer ' } }), e)).status, 401);
});

test('cleanup removes old logs only', async () => {
  const e = env();
  await e.LOGS.put('logs/AAAA-BBBB.gz', new Uint8Array(3));
  await e.LOGS.put('logs/CCCC-DDDD.gz', new Uint8Array(3));
  e.LOGS.m.get('logs/AAAA-BBBB.gz').uploaded = new Date(Date.now() - 31 * 86400_000);
  assert.equal(await cleanup(e), 1);
  assert.deepEqual([...e.LOGS.m.keys()], ['logs/CCCC-DDDD.gz']);
});

test('page and unknown paths', async () => {
  const e = env();
  const page = await worker.fetch(req('/'), e);
  assert.equal(page.status, 200);
  assert.match(await page.text(), /HA Frame/);
  assert.equal((await worker.fetch(req('/x'), e)).status, 404);
});

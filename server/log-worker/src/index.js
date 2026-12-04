/**
 * Server per i log di HA Frame.
 *
 *   POST /upload            il tablet invia il rapporto compresso (gzip): risponde { "code": "K7F2-9QXM" }
 *                           (X-HAFrame-Reason: crash per gli invii automatici dopo un arresto anomalo)
 *   GET  /                  pagina per scaricare un log dal codice (serve la chiave ADMIN_TOKEN)
 *   GET  /logs              elenco dei log            (Authorization: Bearer ADMIN_TOKEN)
 *   GET  /logs/<codice>     testo del log             (Authorization: Bearer ADMIN_TOKEN)
 *   DELETE /logs/<codice>   cancella un log           (Authorization: Bearer ADMIN_TOKEN)
 *
 * Privacy: il rapporto arriva già filtrato dall'app (niente indirizzi, nomi, e-mail, token, nomi di foto).
 * Il server non salva l'indirizzo IP né altri dati di chi invia: solo il file, la versione dell'app e la data.
 * I log vengono cancellati dopo RETENTION_DAYS giorni (attività pianificata ogni notte).
 */

const ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789'; // senza 0/O e 1/I, facili da confondere a voce

export function newCode() {
  const bytes = crypto.getRandomValues(new Uint8Array(8));
  const chars = [...bytes].map(b => ALPHABET[b % ALPHABET.length]).join('');
  return chars.slice(0, 4) + '-' + chars.slice(4);
}

export function validCode(code) {
  return /^[A-HJ-NP-Z2-9]{4}-[A-HJ-NP-Z2-9]{4}$/.test(code);
}

function json(status, body, extra = {}) {
  return new Response(JSON.stringify(body), {
    status, headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store', ...extra },
  });
}

/** Confronto a tempo costante della chiave di amministrazione. */
async function authorized(request, env) {
  const expected = env.ADMIN_TOKEN || '';
  const auth = request.headers.get('Authorization') || '';
  const given = auth.startsWith('Bearer ') ? auth.slice(7) : '';
  if (!expected || !given) return false;
  const enc = new TextEncoder();
  const [a, b] = await Promise.all([enc.encode(given), enc.encode(expected)].map(x => crypto.subtle.digest('SHA-256', x)));
  const x = new Uint8Array(a), y = new Uint8Array(b);
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

async function upload(request, env) {
  const max = parseInt(env.MAX_BYTES || '2097152', 10);
  if (env.UPLOAD_LIMIT) {
    const ip = request.headers.get('CF-Connecting-IP') || 'unknown';
    const { success } = await env.UPLOAD_LIMIT.limit({ key: ip });
    if (!success) return json(429, { error: 'too_many' });
  }
  const declared = parseInt(request.headers.get('Content-Length') || '0', 10);
  if (declared > max) return json(413, { error: 'too_large' });
  const body = new Uint8Array(await request.arrayBuffer());
  if (body.length === 0 || body.length > max) return json(413, { error: 'too_large' });
  if (body[0] !== 0x1f || body[1] !== 0x8b) return json(415, { error: 'gzip_required' });
  // Solo caratteri innocui nella versione (finisce nei metadati).
  const version = (request.headers.get('X-HAFrame-Version') || '').replace(/[^0-9A-Za-z .()_-]/g, '').slice(0, 40);
  // Inviato dall'utente ("manual") o automaticamente dopo un crash ("crash").
  const reason = request.headers.get('X-HAFrame-Reason') === 'crash' ? 'crash' : 'manual';
  let code;
  for (let i = 0; i < 5; i++) {
    code = newCode();
    if (!(await env.LOGS.head(`logs/${code}.gz`))) break;
  }
  await env.LOGS.put(`logs/${code}.gz`, body, {
    httpMetadata: { contentType: 'application/gzip' },
    customMetadata: { version, reason },
  });
  return json(200, { code });
}

async function list(env) {
  const out = [];
  let cursor;
  do {
    const page = await env.LOGS.list({ prefix: 'logs/', cursor, include: ['customMetadata'] });
    for (const o of page.objects) {
      out.push({ code: o.key.slice(5, -3), size: o.size, uploaded: o.uploaded, version: o.customMetadata?.version || '',
        reason: o.customMetadata?.reason || 'manual' });
    }
    cursor = page.truncated ? page.cursor : undefined;
  } while (cursor);
  out.sort((a, b) => (a.uploaded < b.uploaded ? 1 : -1));
  return json(200, { logs: out });
}

async function read(env, code) {
  const obj = await env.LOGS.get(`logs/${code}.gz`);
  if (!obj) return json(404, { error: 'not_found' });
  const text = obj.body.pipeThrough(new DecompressionStream('gzip'));
  return new Response(text, {
    headers: {
      'Content-Type': 'text/plain; charset=utf-8',
      'Content-Disposition': `attachment; filename="haframe-log-${code}.txt"`,
      'Cache-Control': 'no-store',
    },
  });
}

export async function cleanup(env, now = Date.now()) {
  const days = parseInt(env.RETENTION_DAYS || '30', 10);
  const limit = now - days * 86400_000;
  let cursor, removed = 0;
  do {
    const page = await env.LOGS.list({ prefix: 'logs/', cursor });
    const old = page.objects.filter(o => new Date(o.uploaded).getTime() < limit).map(o => o.key);
    if (old.length) { await env.LOGS.delete(old); removed += old.length; }
    cursor = page.truncated ? page.cursor : undefined;
  } while (cursor);
  return removed;
}

const PAGE = `<!doctype html><html lang="it"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>HA Frame · log</title>
<style>body{font-family:system-ui,sans-serif;max-width:640px;margin:40px auto;padding:0 16px}
input,button{font:inherit;padding:10px;border-radius:8px;border:1px solid #ccc;margin:4px 0;width:100%;box-sizing:border-box}
button{background:#03a9f4;color:#fff;border:0;cursor:pointer}table{width:100%;border-collapse:collapse;margin-top:16px}
td{padding:6px;border-top:1px solid #ddd;font-size:.9rem}#msg{color:#c62828}</style></head><body>
<h1>HA Frame · log</h1>
<input id="key" type="password" placeholder="Chiave (ADMIN_TOKEN)" autocomplete="current-password">
<input id="code" placeholder="Codice (es. K7F2-9QXM)" autocapitalize="characters">
<button id="get">Scarica log</button> <button id="all">Elenco</button>
<p id="msg"></p><table id="list"></table>
<script>
const $=id=>document.getElementById(id);$('key').value=sessionStorage.getItem('k')||'';
const h=()=>{sessionStorage.setItem('k',$('key').value);return{Authorization:'Bearer '+$('key').value}};
async function dl(code){$('msg').textContent='';const r=await fetch('/logs/'+encodeURIComponent(code.trim().toUpperCase()),{headers:h()});
if(!r.ok){$('msg').textContent=r.status===401?'Chiave errata':r.status===404?'Codice non trovato':'Errore '+r.status;return}
const a=document.createElement('a');a.href=URL.createObjectURL(await r.blob());a.download='haframe-log-'+code+'.txt';a.click()}
$('get').onclick=()=>dl($('code').value);
$('all').onclick=async()=>{const r=await fetch('/logs',{headers:h()});if(!r.ok){$('msg').textContent=r.status===401?'Chiave errata':'Errore '+r.status;return}
const t=$('list');t.innerHTML='';for(const l of (await r.json()).logs){const tr=t.insertRow();
[l.code,new Date(l.uploaded).toLocaleString(),l.version,l.reason==='crash'?'crash':'manuale',Math.round(l.size/1024)+' KB'].forEach(v=>tr.insertCell().textContent=v);
tr.style.cursor='pointer';tr.onclick=()=>dl(l.code)}};
</script></body></html>`;

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/+$/, '') || '/';
    if (request.method === 'POST' && path === '/upload') return upload(request, env);
    if (request.method === 'GET' && path === '/') {
      return new Response(PAGE, { headers: { 'Content-Type': 'text/html; charset=utf-8', 'X-Frame-Options': 'DENY' } });
    }
    if (path === '/logs' || path.startsWith('/logs/')) {
      if (!(await authorized(request, env))) return json(401, { error: 'unauthorized' });
      if (path === '/logs' && request.method === 'GET') return list(env);
      const code = path.slice(6).toUpperCase();
      if (!validCode(code)) return json(404, { error: 'not_found' });
      if (request.method === 'GET') return read(env, code);
      if (request.method === 'DELETE') { await env.LOGS.delete(`logs/${code}.gz`); return json(200, { ok: true }); }
    }
    return json(404, { error: 'not_found' });
  },

  async scheduled(event, env, ctx) {
    ctx.waitUntil(cleanup(env));
  },
};

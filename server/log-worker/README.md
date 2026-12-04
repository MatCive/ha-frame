# Server per i log di HA Frame (Cloudflare)

Riceve il log diagnostico quando sul tablet si sceglie **Impostazioni → Diagnostica e log → Carica il log per
l'assistenza** (oppure il pulsante nella pagina web del tablet) e, se attivato, dopo ogni crash. Il tablet mostra un codice breve, es.
`K7F2-9QXM`, che chi ha il problema comunica allo sviluppatore.

- È un Cloudflare Worker con un bucket R2. Rientra nei piani gratuiti.
- **Privacy (GDPR):**
  - il log arriva già filtrato dall'app: niente indirizzi, nomi, e-mail, token né nomi di foto;
  - il server non salva l'indirizzo IP né altri dati di chi invia;
  - i log vengono cancellati da soli dopo 30 giorni (`RETENTION_DAYS` in `wrangler.toml`).
- **Sicurezza:**
  - il tablet può solo caricare: leggere ed elencare i log richiede la chiave `ADMIN_TOKEN`, che conosci solo tu;
  - massimo 5 invii al minuto dallo stesso indirizzo e 2 MB per file.

## Prima installazione (una volta sola, circa 10 minuti)

Servono un account Cloudflare gratuito (https://dash.cloudflare.com/sign-up) e Node.js 18 o successivo sul
computer.

```bash
cd server/log-worker
npx wrangler login                          # si apre il browser: accedi a Cloudflare e autorizza
npx wrangler r2 bucket create haframe-logs  # il bucket dove finiscono i log
openssl rand -hex 24                        # genera una chiave lunga: copiala e conservala
npx wrangler secret put ADMIN_TOKEN         # incolla la chiave quando la chiede
npx wrangler deploy                         # pubblica il Worker
```

L'ultimo comando stampa l'indirizzo del Worker, es. `https://haframe-log.tuonome.workers.dev`.

Poi, su GitHub:

1. apri **Settings → Secrets and variables → Actions → Variables → New repository variable**;
2. come nome scrivi `HAFRAME_LOG_UPLOAD_URL`, come valore l'indirizzo del Worker;
3. pubblica una nuova versione, come sempre.

Dalla versione 0.11.0 il tablet mostra il nuovo pulsante appena conosce l'indirizzo: subito con una versione
compilata dopo aver creato la variabile, oppure al primo controllo degli aggiornamenti.

## Leggere un log

Apri l'indirizzo del Worker nel browser, inserisci la chiave e il codice e premi **Scarica log**. **Elenco**
mostra tutti i log ancora presenti, con data, versione dell'app e motivo: *manuale* (inviato dall'utente) o *crash*
(inviato da solo dopo un arresto anomalo, se sul tablet è attivo *Carica automaticamente dopo un crash*).

Da terminale:

```bash
curl -H "Authorization: Bearer LA_TUA_CHIAVE" https://haframe-log.tuonome.workers.dev/logs/K7F2-9QXM
curl -H "Authorization: Bearer LA_TUA_CHIAVE" https://haframe-log.tuonome.workers.dev/logs
curl -X DELETE -H "Authorization: Bearer LA_TUA_CHIAVE" https://haframe-log.tuonome.workers.dev/logs/K7F2-9QXM
```

## Cambiare indirizzo

1. Aggiorna la variabile `HAFRAME_LOG_UPLOAD_URL` su GitHub.
2. Riesegui l'ultimo rilascio: **Actions → Release → ultima esecuzione → Re-run all jobs**. Il nuovo `latest.json`
   contiene l'indirizzo aggiornato.
3. I tablet lo leggono al controllo aggiornamenti successivo, anche senza installare una nuova versione.

Se svuoti la variabile, il pulsante sparisce.

## Modifiche al Worker

- Prove: `npm test` (Node 18 o successivo, nessuna dipendenza da installare).
- Pubblicazione: `npx wrangler deploy`.
- Le prove girano anche su GitHub a ogni push.

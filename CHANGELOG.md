# Novità · Changelog

Le stesse note sono mostrate nell'app (*Impostazioni → Novità*) e lette da `app/src/main/assets/changelog.json`.

## 0.11.1 · 2026-12-23

- Android 15 e successivi: in impostazioni, configurazione guidata e orari la barra del titolo non copre più le prime voci. ·
  Android 15 and later: in settings, setup and schedules the title bar no longer covers the first items.
- Impostazioni → Informazioni: link all'informativa sulla privacy. · Settings → About: link to the privacy policy.

## 0.11.0 · 2026-12-04

- Impostazioni dalla pagina web del tablet, attive solo con il PIN amministrazione impostato; token e PIN mai
  mostrati. · Settings from the tablet web page, available only when the admin PIN is set; tokens and PINs never shown.
- Configurazione guidata anche da remoto (PIN amministrazione): indirizzo di Home Assistant, prova e conclusione. ·
  Guided setup also from the web page (admin PIN): Home Assistant address, test and completion.
- Caricamento del log per l'assistenza (sul tablet o dalla pagina web) su un Cloudflare Worker
  (`server/log-worker`), con codice da comunicare e cancellazione dopo 30 giorni; indirizzo nella variabile
  GitHub `HAFRAME_LOG_UPLOAD_URL`, aggiornabile senza nuova versione tramite latest.json. · Upload the log for
  support to a Cloudflare Worker, with a code to pass on and deletion after 30 days; address in the GitHub
  variable `HAFRAME_LOG_UPLOAD_URL`, updatable through latest.json.
- Caricamento automatico del log dopo un crash (facoltativo, disattivato di serie; al riavvio, massimo 3 al
  giorno). · Optional automatic log upload after a crash (off by default; on restart, at most 3 a day).
- Pressione prolungata ancora più tollerante con l'alimentatore collegato: il touchscreen può perdere il dito fino a
  ~450 ms e ritrovarlo spostato di ~1 cm; tremolio ammesso ~9 mm. Funziona anche toccando ripetutamente nello stesso
  punto per un secondo. · Even more tolerant long press with the charger connected (gaps up to ~450 ms, re-touch
  within ~1 cm, jitter ~9 mm); repeated taps on the same spot for a second also work.
- Log: durata, pause e tremolio di ogni tocco. · Log: duration, pauses and jitter of every touch.

## 0.10.1 · 2026-12-04

- **Pulsante Indietro** (freccia in alto a sinistra) in tutte le pagine delle impostazioni.
- **Pressione prolungata più affidabile con l'alimentatore collegato**: tollera il dito che per il touchscreen
  "si stacca" per un attimo (rimbalzi), i picchi di disturbo isolati e le dita fantasma.
- **Impostazioni con un tocco semplice**: tocca la cornice per aprire Home Assistant, poi l'ingranaggio in basso a sinistra.

---

- **Back button** (arrow at the top left) on every settings page.
- **More reliable long press with the charger connected**: tolerates brief finger "lifts" (bounces), isolated noise
  spikes and ghost fingers.
- **Settings with a simple tap**: tap the frame to open Home Assistant, then the gear at the bottom left.

## 0.10.0 · 2026-12-04

- **Home Assistant tra le foto**: ogni N foto la cornice mostra la dashboard per alcuni secondi, poi torna alle foto
  (*Impostazioni → Cornice digitale*). Se qualcuno la tocca resta aperta come al solito.
- **Registro (log) su file** con livello di dettaglio a scelta (nessuno, solo errori, tutto) e giorni di conservazione.
- **Privacy (GDPR)**: il log non contiene dati personali. Indirizzi di Home Assistant/Immich, nomi di host,
  entità, album, e-mail, numeri di telefono, IP pubblici, token, chiavi, PIN e nomi delle foto vengono oscurati
  prima di essere scritti; il rapporto include solo le righe di HA Frame (nessun messaggio della dashboard).
- **Invio del log** allo sviluppatore direttamente dal tablet (*Impostazioni → Diagnostica e log*); il log su file
  è incluso anche nel rapporto scaricabile dalla pagina web.
- **Novità**: elenco delle modifiche di ogni versione, mostrato anche dopo ogni aggiornamento.
- **Impostazioni riorganizzate in sezioni** (Foto, Cornice digitale, Orari, Home Assistant, Luminosità, Batteria,
  Aggiornamenti, Sistema, Diagnostica e log): niente più un'unica pagina lunghissima.

---

- **Home Assistant between photos**: every N photos the frame shows the dashboard for a few seconds, then goes back
  to the photos (*Settings → Digital frame*). If someone touches it, it stays open as usual.
- **File log** with selectable detail level (none, errors only, everything) and retention days.
- **Privacy (GDPR)**: the log contains no personal data. Addresses, host, entity and album names, e-mails, phone
  numbers, public IPs, tokens, keys, PINs and photo names are masked before being written.
- **Send the log** to the developer directly from the tablet (*Settings → Diagnostics and log*); the file log is also
  included in the report downloadable from the web page.
- **What's new**: list of the changes of every version, also shown after each update.
- **Settings reorganized into sections**: no more one very long page.

## 0.9.0 · 2026-12-01

- Integrazione Immich: album, ricordi "in questo giorno" e preferiti nella presentazione. · Immich integration: albums,
  "on this day" memories and favorites in the slideshow.
- Corretto l'aggiornamento automatico sui tablet senza root. · Fixed self-update on tablets without root.

## 0.8.1 · 2026-11-30

- Schermata Informazioni, intervallo di misura della luminosità configurabile. · About screen, configurable brightness
  measurement interval.

## 0.8.0 · 2026-11-30

- Prima beta pubblica. · First public beta.

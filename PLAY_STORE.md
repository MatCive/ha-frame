# Pubblicazione su Google Play

Guida per pubblicare la variante **play**. I passi 1–3 si fanno una volta; dal 4 in poi si lavora nella Play Console.
Regole verificate il 23 dicembre 2026: in caso di differenze vale quello che chiede la Console.

| Materiale | Dove si trova |
|---|---|
| Testi della scheda (it-IT, en-US) | [`store/listing/`](store/listing) |
| Icona e immagine in evidenza | [`store/graphics/`](store/graphics) |
| Screenshot 1920×1080 (tablet) e 1080×1920 (telefono) | [`store/screenshots/`](store/screenshots) |
| Privacy policy (it + en) | [`docs/privacy/index.html`](docs/privacy/index.html) |
| Bundle firmato | workflow *Play Store bundle* |

Gli screenshot vengono dalla variante play su un emulatore Android 16. Le foto usate come esempio sono di
[Unsplash](https://unsplash.com/license) (tramite picsum.photos); la dashboard è la demo pubblica di Home Assistant.

## Cosa cambia nella variante play

- Niente aggiornamento automatico né `REQUEST_INSTALL_PACKAGES`: le app dello Store si aggiornano solo da Google Play.
- Niente link alla guida per i tester, che spiega come installare l'APK.
- **Firma diversa dalla variante sideload.** Il certificato degli APK sideload è di tipo debug
  (`CN=Android Debug`) e [Google Play non lo accetta](https://developer.android.com/studio/publish/app-signing).
  Chi ha installato l'APK deve quindi **disinstallarlo** prima di passare alla versione Play: foto e impostazioni
  sul tablet si perdono. I tablet che restano sulla variante sideload continuano ad aggiornarsi come prima.

## 1. Pubblicare la privacy policy

GitHub → repository → *Settings → Pages* → *Deploy from a branch* → `main`, cartella `/docs` → *Save*.
Dopo qualche minuto la pagina è su **https://matcive.github.io/ha-frame/privacy/**, lo stesso indirizzo aperto
dall'app (*Impostazioni → Informazioni*).

## 2. Chiave di caricamento

La chiave di caricamento serve a Google per riconoscere chi carica i bundle. La chiave che firma le app installate
la genera e la conserva Google (**Play App Signing**). Se perdi quella di caricamento puoi chiederne la sostituzione.

GitHub → *Settings → Secrets and variables → Actions → Secrets*:

| Secret | Valore |
|---|---|
| `PLAY_UPLOAD_KEYSTORE_B64` | keystore PKCS12 in base64, su una riga |
| `PLAY_UPLOAD_STORE_PASSWORD` | password del keystore |

Per crearne una nuova (alias `upload`):

```bash
keytool -genkeypair -storetype PKCS12 -keystore upload-key.p12 -alias upload -keyalg RSA -keysize 4096 -validity 10950
base64 -w0 upload-key.p12 > upload-key.b64
```

Non mettere mai la chiave o la password nel repository.

## 3. Generare il bundle

GitHub → *Actions → Play Store bundle → Run workflow*. Alla fine scarica `HAFrame-play-aab` dagli *Artifacts*,
estrai lo zip e carica il file `.aab` nella Console.

La Console rifiuta un `versionCode` già usato: prima di ogni nuovo caricamento aumenta `versionCode` e `versionName`
in `app/build.gradle.kts`.

## 4. Creare l'app nella Console

*Home → Crea app*: nome `HA Frame: photo & wall panel`, lingua predefinita inglese (Stati Uniti), app, gratuita.
Un'app pubblicata come gratuita non può diventare a pagamento.

Scheda dello Store: copia testi e immagini dalla tabella in alto e aggiungi la traduzione italiana.
Categoria: **Casa** (House & Home). Usa un'e-mail di contatto che puoi rendere pubblica.

## 5. Contenuti dell'app: risposte

| Sezione | Risposta |
|---|---|
| Norme sulla privacy | `https://matcive.github.io/ha-frame/privacy/` |
| Annunci | No |
| Accesso all'app | Alcune funzioni richiedono informazioni: vedi il testo sotto |
| Classificazione dei contenuti | Categoria utilità; nessun contenuto sensibile, nessuna interazione tra utenti, nessun acquisto |
| Pubblico di destinazione | 18 anni e oltre |
| App di notizie / governative / finanziarie / sulla salute | No |
| ID pubblicità | No |

**Accesso all'app** (testo per i revisori):

> No account is needed. On first launch, enter https://demo.home-assistant.io as the Home Assistant address (a public demo), tap Next, then Start. To add photos, open the address shown on the tablet from a computer or phone on the same Wi-Fi network and enter the upload PIN shown on the setup screen. Tap the photo frame to open the dashboard. Long-press it to open the settings.

### Sicurezza dei dati

L'app può inviare i log al server di assistenza, quindi la risposta giusta **non** è "nessun dato raccolto".

| Domanda | Risposta |
|---|---|
| L'app raccoglie o condivide dati? | Sì |
| I dati sono criptati in transito? | Sì |
| Gli utenti possono chiedere l'eliminazione? | Sì (con il codice del log; comunque eliminati dopo 30 giorni) |
| Tipi di dati | *Informazioni e prestazioni dell'app* → **Log degli arresti anomali** e **Diagnostica** |
| Raccolti o condivisi? | Raccolti, non condivisi (Cloudflare è un fornitore di servizi) |
| Trattamento temporaneo? | No |
| Obbligatori o facoltativi? | Facoltativi: l'utente sceglie se inviarli |
| Finalità | Analisi (comprende la diagnosi e la correzione dei problemi) |

Foto, token, indirizzi e immagini della fotocamera non arrivano allo sviluppatore. Se compili il bundle senza la
variabile `HAFRAME_LOG_UPLOAD_URL`, il caricamento dei log non compare nell'app: in quel caso aggiorna le risposte.

### Servizio in primo piano: `specialUse`

- **Descrizione**
  > HA Frame turns a tablet into an always-on wall photo frame. The foreground service runs the local web server used to upload photos and control the frame from the home network, applies the photo and screen schedules, and keeps the battery between the two levels chosen by the user through a smart plug. No other foreground service type covers this use. A notification is shown while the service is running.
- **Effetto se rinviato o interrotto**
  > The upload page becomes unreachable, the screen does not follow the schedule, and the smart plug may stay on or off, so the battery can overcharge or run down.
- **Video**: 30–60 secondi, caricato su YouTube come *non in elenco*. Inquadra il tablet e mostra:
  1. l'app aperta e la notifica del servizio;
  2. il telefono che inquadra il QR code e carica una foto, che compare sulla cornice;
  3. *Impostazioni → Batteria* con le soglie e la presa smart;
  4. *Impostazioni → Orari* con i programmi settimanali.

### Se la Console chiede altri chiarimenti

| Permesso | Testo |
|---|---|
| Amministratore dispositivo | Optional. The only policy requested is force-lock, used to turn the screen off at the times set by the user. The user enables it from the settings and can disable it at any time. |
| `SCHEDULE_EXACT_ALARM` | Turns the screen on and off at the times set by the user. If the permission is not granted, the app uses inexact alarms. |
| `CAMERA` | Optional. Estimates ambient light for automatic brightness on tablets without a light sensor. Requested only when the user picks this option. No image is saved or transmitted. |

## 6. Test chiuso e produzione

Gli account personali creati dopo il 13 novembre 2023 devono avere
[almeno 12 tester iscritti per 14 giorni consecutivi](https://support.google.com/googleplay/android-developer/answer/14151465?hl=it).

1. Facoltativo: *Test interno* per provare il bundle sul tuo tablet. Questi tester **non** contano per i 12.
2. *Testa e rilascia → Test → Test chiusi*: scegli i paesi, carica il bundle e invia in revisione.
3. Tester: crea un **Gruppo Google** e indicalo nella scheda *Tester*. Chi risponde all'annuncio entra nel gruppo da solo,
   senza che tu debba raccogliere le e-mail.
4. Dopo l'approvazione compare il **link di iscrizione**. Ogni tester entra nel gruppo, apre il link, accetta e installa dallo Store.
   Chi ha già l'APK deve prima disinstallarlo.
5. Punta a 15–20 iscritti: chi esce e rientra ricomincia i 14 giorni.
6. Annota i commenti ricevuti e le correzioni fatte: servono nel modulo *Richiedi accesso alla produzione*.

## Lista di controllo

- [ ] GitHub Pages attivo e pagina della privacy raggiungibile
- [ ] Secrets della chiave di caricamento impostati
- [ ] Bundle generato e provato con il test interno
- [ ] Scheda dello Store completa in inglese e italiano
- [ ] Contenuti dell'app e video del servizio in primo piano
- [ ] Test chiuso approvato, 12 tester iscritti per 14 giorni
- [ ] Richiesta di accesso alla produzione

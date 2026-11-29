# Pubblicazione su Google Play

Stato della preparazione e passi che restano da fare (alcuni si possono fare solo dalla Play Console).

## Già pronto nel progetto

- **targetSdk 36** (requisito Play per le nuove app e gli aggiornamenti), minSdk 23 (Android 6.0).
- **Lingue**: inglese (predefinita) e italiano, scelta anche dentro l'app. Il bundle include sempre tutte le lingue
  (`bundle.language.enableSplit = false`), necessario perché la lingua si cambia dall'app.
- **Edge-to-edge** (obbligatorio da Android 15): le schermate normali rispettano le barre di sistema.
- **Nessun permesso a rischio di rifiuto**: tolto `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` (si apre l'elenco di sistema);
  nessun `QUERY_ALL_PACKAGES` (si usano `<queries>` mirate per browser e app kiosk).
- **Firma di release** da `keystore.properties` (escluso da git).

La variante **play** non contiene l'aggiornamento automatico né il permesso `REQUEST_INSTALL_PACKAGES`
(le app dello Store non possono aggiornarsi da sole). Usa una chiave di caricamento **diversa** da quella
della variante sideload.

## 1. Chiave di caricamento e bundle

```bash
keytool -genkeypair -v -keystore upload-key.jks -keyalg RSA -keysize 2048 -validity 10000 -alias upload
```

Crea `keystore.properties` nella cartella principale del progetto (non committarlo):

```properties
storeFile=/percorso/upload-key.jks
storePassword=...
keyAlias=upload
keyPassword=...
```

```bash
./gradlew bundlePlayRelease  # → app/build/outputs/bundle/playRelease/app-play-release.aab
```

Nella Play Console attiva **Play App Signing** e carica l'`.aab`. Conserva la chiave in un posto sicuro.

## 2. Dichiarazioni richieste dalla Play Console

| Voce | Cosa dichiarare |
|---|---|
| **Servizio in primo piano `specialUse`** | Motivo: server web locale per caricare le foto dalla rete di casa e gestione della ricarica di un tablet usato come cornice sempre accesa. La Console chiede anche un breve video che mostri la funzione. |
| **Amministratore dispositivo** | Usato solo per `force-lock` (spegnere lo schermo agli orari scelti dall'utente). È attivato dall'utente e spiegato nell'app prima della richiesta. |
| **Allarmi esatti** (`SCHEDULE_EXACT_ALARM`) | Accensione/spegnimento dello schermo agli orari impostati. Se l'utente non concede il permesso l'app usa allarmi non esatti. |
| **Fotocamera** (`CAMERA`) | Facoltativa: misura della luce ambiente quando il tablet non ha il sensore di luce. Richiesta solo se l'utente sceglie questa modalità; nessuna immagine salvata o trasmessa. Va indicata nella sezione Sicurezza dei dati come “non raccolta”. |
| **App Home (launcher)** | La categoria HOME è facoltativa: l'utente sceglie se usare HA Frame come schermata principale (kiosk). |
| **Sicurezza dei dati** | Nessun dato raccolto né condiviso con terzi; tutto resta sul dispositivo e nella rete locale (vedi bozza privacy sotto). |
| **Destinatari** | Adulti; nessun contenuto per bambini. |

La **modalità root** della ricarica esegue `su`: è consentita, ma va descritta nella scheda come funzione facoltativa
per dispositivi con root.

## 3. Scheda dello Store

- **Nome**: evita di far sembrare l'app ufficiale di Home Assistant (marchio della Open Home Foundation).
  Esempio: *“HA Frame – photo frame for Home Assistant”*, e nella descrizione “compatibile con Home Assistant,
  non affiliata”.
- **Icona 512×512** e **immagine in evidenza 1024×500**: da creare (l'icona attuale è provvisoria).
- **Screenshot** tablet 7" e 10" (almeno 2 per tipo): cornice, dashboard, configurazione guidata, pagina web di caricamento.
- **Descrizione breve** (max 80 caratteri):
  - EN: *Turn an old tablet into a photo frame and Home Assistant wall panel.*
  - IT: *Trasforma un vecchio tablet in cornice digitale e pannello per Home Assistant.*

## 4. Privacy policy (bozza da pubblicare a un URL pubblico)

> HA Frame does not collect, store or share any personal data with the developer or with third parties.
> Photos uploaded through the local web page are stored only on the device. The Home Assistant address and
> access token entered by the user are stored only on the device and are sent only to the user's own
> Home Assistant server. The app has no analytics, advertising or crash-reporting services.
> The built-in web server is reachable only from the local network and is protected by a PIN.
> If the user enables the camera-based brightness option, the front camera is opened briefly to measure
> ambient light; frames are processed in memory only and are never saved or transmitted.

## 5. Prima della pubblicazione

- [ ] Provare l'app su almeno un dispositivo Android recente (13+) oltre al tablet Android 6.
- [ ] Ricordare che la CI produce APK di debug: il bundle per lo Store va generato con `bundleRelease` e la chiave di caricamento.
- [ ] Pubblicare prima su **test interno**, poi test chiuso (per gli account sviluppatore personali nuovi Google
      richiede un test chiuso con almeno 12 tester per 14 giorni prima della produzione).

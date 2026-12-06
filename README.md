# HA Frame

> 🧪 **Beta testers:** [installation & testing guide](TESTING.md) · [guida per i tester](TESTING.it.md) · [download](https://github.com/MatCive/ha-frame/releases/latest)

App Android per trasformare un vecchio tablet (anche **Android 6.0**) in una **cornice digitale** sempre accesa
che, al tocco, apre la dashboard di **Home Assistant**.

| Funzione | Come funziona |
|---|---|
| Cornice digitale | Foto a schermo intero con transizioni (dissolvenza, scorrimento, zoom), effetto Ken Burns, sfondo sfocato, ora e data (attivabili separatamente). Fascia oraria opzionale (fuori fascia mostra un orologio). |
| Caricamento foto da remoto | Il tablet espone una pagina web (`http://IP-TABLET:8080`), raggiungibile anche con un **QR code** (eventualmente fisso in un angolo della cornice): trascini le foto da PC o smartphone, le vedi in galleria, le elimini. Protetta da un **PIN dedicato**. |
| Foto da Immich | Collega il tuo server [Immich](https://immich.app) (indirizzo + chiave API) da *Impostazioni → Foto → Immich*: scegli uno o più **album**, i **Ricordi** ("in questo giorno" negli anni passati) e/o le **preferite**. Le anteprime vengono scaricate sul tablet e sincronizzate ogni ora, così la cornice funziona anche se il server non è raggiungibile. |
| Batteria sempre in carica | Mantiene la batteria tra due soglie (default **40–80%**) spegnendo e riaccendendo una **presa smart** tramite Home Assistant (oppure, con root, il caricatore). |
| Home Assistant tra le foto | Facoltativo: ogni N foto (3, 5, 10, 20, 50) la cornice mostra la dashboard per un tempo a scelta (10 s – 5 min), poi torna alle foto. Se qualcuno la tocca resta aperta come al solito. *Impostazioni → Cornice digitale → Home Assistant tra le foto* (solo con il browser integrato). |
| Tocco → Home Assistant | Un tocco apre la dashboard in un browser integrato a schermo intero; dopo 2 minuti senza tocchi torna alle foto. La dashboard viene **precaricata e tenuta in memoria**, quindi si apre all'istante senza ricaricare. In alternativa puoi scegliere un browser o un'app kiosk (es. Kiosk Browser, Fully Kiosk): l'elenco mostra solo quelle installate. |
| Luminosità automatica | La luminosità segue la luce della stanza: sensore di luce del tablet, fotocamera frontale (se manca il sensore), un sensore di Home Assistant o la posizione del sole; oppure la imposta un'automazione. |
| Aggiornamenti automatici | Controlla periodicamente un tuo spazio (es. Cloudflare R2), verifica e installa le nuove versioni e riapre la cornice. Verifica e installazione anche a mano da *Impostazioni → Aggiornamenti*. Vedi [UPDATES.md](UPDATES.md). |
| Lingue | Italiano e inglese, scelta dall'app (configurazione guidata o *Impostazioni → Sistema → Lingua*). |
| Impostazioni da remoto | Dalla pagina web del tablet si modificano **tutte le impostazioni** del menu (stesse sezioni e voci) e si completa la **configurazione guidata** (indirizzo di Home Assistant, prova, fine) senza toccare la cornice. Per sicurezza è attiva **solo se sul tablet è impostato il PIN amministrazione** e si usa con quel PIN; token e PIN non vengono mai mostrati. |
| Diagnostica e log | Registro su file con dettaglio a scelta (**nessuno**, **solo errori**, **tutto**) e giorni di conservazione (1–30). Da *Impostazioni → Diagnostica e log* lo si visualizza, lo si elimina o lo si **invia allo sviluppatore** (e-mail, Telegram, Drive…); si scarica anche dalla pagina web del tablet. Con il server di assistenza configurato (`server/log-worker`, Cloudflare) lo si **carica con un tocco** e si ottiene un codice da comunicare; viene cancellato dopo 30 giorni. Facoltativo (disattivato di serie): **caricamento automatico dopo un crash**, al riavvio, al massimo 3 volte al giorno. **Nessun dato personale**: indirizzi, nomi di host, entità e album, e-mail, telefoni, IP pubblici, token, chiavi, PIN e nomi delle foto vengono oscurati prima della scrittura (`Privacy`), e il rapporto include solo le righe di HA Frame, non i messaggi della dashboard. |
| Novità | *Impostazioni → Novità* elenca le modifiche di ogni versione; dopo un aggiornamento la cornice mostra da sola quelle nuove. Elenco completo in [CHANGELOG.md](CHANGELOG.md). |
| Programmi settimanali | Per ogni giorno della settimana **più fasce orarie** per le foto e per l'accensione dello schermo (es. feriali 7–9 e 17–23:30, weekend 8–24). Se accendi lo schermo a mano fuori orario resta acceso per 3 minuti. |

## Screenshot

| | |
|---|---|
| ![Panoramica](docs/screenshots/01_overview.png) | ![Cornice](docs/screenshots/02_slideshow.png) |
| ![Configurazione](docs/screenshots/04_setup_home_assistant.png) | ![QR e PIN](docs/screenshots/05_setup_qr_pin.png) |
| ![Orari settimanali](docs/screenshots/06_weekly_schedule.png) | ![Pagina di caricamento](docs/screenshots/08_phone_upload.png) |

## Gesti sulla cornice

- **tocco**: apre Home Assistant
- **scorrimento a sinistra/destra**: foto successiva/precedente
- **pressione prolungata** (~1 secondo, oppure tocchi ripetuti nello stesso punto per un secondo): impostazioni (con PIN opzionale)

I gesti tollerano i disturbi del touchscreen tipici di alimentatori e cavi di sola alimentazione (il punto
di contatto “trema” di qualche millimetro, il dito sembra staccarsi per un attimo, compaiono picchi o dita fantasma).
Se la pressione prolungata non funziona comunque, le impostazioni si aprono anche:
- con un **tocco**: tocca la cornice per aprire Home Assistant, poi l'**ingranaggio** in basso a sinistra;
- dalla pagina web del tablet: *Stato del tablet → Apri impostazioni sul tablet* (PIN amministrazione).

Nelle impostazioni la **freccia in alto a sinistra** torna alla sezione precedente e, dalla pagina principale, alla cornice.

## Installazione

1. Scarica l'APK dall'[ultima Release](https://github.com/MatCive/ha-frame/releases/latest).
   Guida per i beta tester: [italiano](TESTING.it.md) · [English](TESTING.md).
2. Sul tablet abilita *Impostazioni → Sicurezza → Origini sconosciute* e installa l'APK.
3. Al primo avvio si apre la **configurazione guidata**:
   - **Passo 1 – Home Assistant**: l'app cerca da sola il server nella rete (mDNS) e mostra gli indirizzi trovati;
     in alternativa scrivi l'indirizzo (basta l'IP: `http://` e la porta `8123` vengono aggiunti in automatico)
     e premi **Prova connessione**;
   - **Passo 2 – Foto**: un **QR code** da inquadrare con lo smartphone apre la pagina di caricamento.
     Qui vedi (e puoi cambiare) il **PIN per caricare le foto**, generato automaticamente, e scegli se
     mostrare **ora**, **data** e il **QR code fisso in un angolo** sopra le foto.
   - In alto a destra del passo 1 puoi cambiare la **lingua**.

   La configurazione si può ripetere da *Impostazioni → Home Assistant → Configurazione guidata*.
4. Tieni premuto sullo schermo per entrare nelle impostazioni e:
   - **Amministratore dispositivo** → attivalo (serve solo per spegnere lo schermo agli orari programmati);
   - **Imposta come schermata Home** → scegli HA Frame come app Home predefinita (modalità kiosk, riparte da sola);
   - **Escludi dall'ottimizzazione batteria**.
5. In *Impostazioni Android → Sicurezza → Blocco schermo* scegli **Nessuno**: così la riaccensione programmata
   mostra subito le foto senza schermata di sblocco.
6. Consigliato: aggiorna **Android System WebView** dal Play Store. Se la dashboard di Home Assistant non viene
   visualizzata bene con la WebView di Android 6, installa un browser kiosk (es. Kiosk Browser) e sceglilo in
   *Impostazioni → Home Assistant → Al tocco apri con*. Se in seguito lo disinstalli, l'app torna da sola al
   browser integrato.

L'app parte da sola all'accensione del tablet.

## Caricare le foto

### PIN e sicurezza

| PIN | Dove si imposta | Cosa protegge |
|---|---|---|
| **PIN caricamento foto** | generato al primo avvio; visibile e modificabile nella configurazione guidata e in *Impostazioni → Foto* | caricare, vedere ed eliminare le foto dalla pagina web |
| **PIN amministrazione (API)** | *Impostazioni → Sistema* (facoltativo) | stato del tablet e comandi (schermo, ricarica) usati da Home Assistant e dalla pagina web, impostazioni e configurazione da remoto (senza questo PIN non sono disponibili); vale anche per le foto |
| **PIN impostazioni** | *Impostazioni → Sistema* (facoltativo) | accesso alle impostazioni con la pressione prolungata |

Il QR code può essere visibile a tutti (anche agli ospiti), ma senza PIN la pagina mostra solo la richiesta di PIN.
Dopo 5 PIN sbagliati lo stesso dispositivo viene bloccato per 5 minuti. Chi entra con il solo PIN foto non vede
i comandi del tablet.

Dallo smartphone, collegato alla stessa rete Wi‑Fi, inquadra il **QR code**: lo trovi nella schermata della cornice
finché non ci sono foto e in *Impostazioni → Foto → Mostra il QR code per caricare le foto*. In alternativa apri nel browser
l'indirizzo mostrato nelle impostazioni (es. `http://192.168.1.50:8080`).
L'opzione *Ridimensiona a 1920 px* (attiva di default) riduce le foto nel browser prima dell'invio: upload più
veloce e meno memoria usata dal tablet.

**Da fuori casa**: il server è raggiungibile solo dalla rete locale. Le soluzioni più semplici sono
una VPN come **Tailscale** o **WireGuard** (anche come add-on di Home Assistant). Non esporre la porta 8080 su Internet
senza VPN; in ogni caso imposta il **PIN pagina web**.

## Batteria: come funziona e perché

Un'app Android **senza root non può interrompere la ricarica**: è il sistema a decidere. Tenere un tablet sempre
al 100% gonfia e rovina la batteria in pochi mesi, quindi HA Frame offre tre modalità (*Impostazioni → Batteria*):

1. **Presa smart via Home Assistant (consigliata)** – colleghi l'alimentatore a una presa smart già presente in HA.
   L'app legge la batteria e chiama l'API di HA: spegne la presa all'80% e la riaccende al 40%.
   Serve un *token di accesso a lunga durata* (Profilo utente HA → Sicurezza) e l'entità, es. `switch.presa_tablet`.
   Sotto il 15% la ricarica viene sempre riattivata, e il comando viene ripetuto se lo stato reale non corrisponde.
2. **Root** – su tablet con root l'app scrive nei file del caricatore del kernel (`charging_enabled`, `input_suspend`, …).
   Funziona solo su alcuni modelli.
3. **Disattivato** – lo stato della batteria è comunque disponibile su `/api/status`, così puoi gestire tutto da un'automazione HA
   (esempio sotto).

## Luminosità che segue la luce dell'ambiente

*Impostazioni → Luminosità dello schermo → Segui la luce dell'ambiente*:

| Sorgente | Come funziona | Note |
|---|---|---|
| **Automatico** | usa il sensore di luce se c'è, altrimenti la fotocamera | consigliato |
| **Sensore di luce del tablet** | lo stesso sensore della luminosità automatica di Android | preciso, nessun permesso, consumo trascurabile |
| **Fotocamera frontale** | una misura al minuto: apre la fotocamera a bassa risoluzione per ~2 s e stima la luce da tempo di esposizione, ISO e luminosità media | serve il permesso fotocamera; nessuna immagine viene salvata o inviata. Su alcune fotocamere vecchie la stima è approssimativa |
| **Home Assistant** | legge ogni minuto un sensore di illuminamento in lux (es. sensori di movimento Hue/Aqara) oppure `sun.sun` (altezza del sole) | serve il token di Home Assistant |

La luce viene convertita in luminosità con una curva logaritmica (come la percepisce l'occhio) tra la
**luminosità minima** e **massima** impostate: buio → minima, ~400 lux (stanza ben illuminata) → massima.
I cambi sono graduali. In modalità orologio la luminosità è dimezzata. La voce *Misura attuale* mostra la lettura in tempo reale.

Home Assistant può anche imporre la luminosità con un'automazione (vedi `rest_command.tablet_luminosita` sotto).
Funziona sulle schermate dell'app (cornice e dashboard integrata), non su browser esterni.

## Integrazione con Home Assistant

Il tablet espone una piccola API REST. Se hai impostato il **PIN amministrazione** aggiungi l'header `X-Pin: <pin>`
(negli esempi sotto: `headers: { X-Pin: "1234" }` in ogni `rest`/`rest_command`). Le API delle foto richiedono
il PIN foto o quello di amministrazione.

| Metodo | Percorso | Descrizione |
|---|---|---|
| GET | `/api/status` | batteria, ricarica, schermo, modalità, numero foto, spazio libero |
| POST | `/api/screen/on` · `/api/screen/off` | accende / spegne lo schermo |
| POST | `/api/slideshow/next` · `/api/slideshow/prev` | foto successiva / precedente |
| GET/POST | `/api/schedule` | programmi settimanali; POST con `screen=`, `photos=`, `screen_enabled=`, `photos_enabled=` (formato `1=07:00-09:00,17:00-23:30;6=08:00-00:00`, 1 = lunedì) |
| POST | `/api/brightness?value=0..100` · `?value=auto` | imposta la luminosità / torna alla regolazione automatica |
| POST | `/api/charge/on` · `/api/charge/off` | forza la ricarica (secondo la modalità impostata) |
| GET | `/api/photos` | elenco foto |
| POST | `/api/upload` | carica una foto (multipart, campo `photo`) |
| DELETE | `/api/photos/<nome>` | elimina una foto |

Esempio di `configuration.yaml`:

```yaml
rest:
  - resource: http://192.168.1.50:8080/api/status
    scan_interval: 60
    sensor:
      - name: "Tablet batteria"
        unique_id: haframe_battery
        value_template: "{{ value_json.battery_level }}"
        unit_of_measurement: "%"
        device_class: battery
      - name: "Tablet modalità"
        unique_id: haframe_mode
        value_template: "{{ value_json.mode }}"
    binary_sensor:
      - name: "Tablet in carica"
        unique_id: haframe_charging
        value_template: "{{ value_json.charging }}"
        device_class: battery_charging
      - name: "Tablet schermo"
        unique_id: haframe_screen
        value_template: "{{ value_json.screen_on }}"

rest_command:
  tablet_schermo_on:
    url: http://192.168.1.50:8080/api/screen/on
    method: POST
  tablet_schermo_off:
    url: http://192.168.1.50:8080/api/screen/off
    method: POST
  tablet_luminosita:
    # es. azione: rest_command.tablet_luminosita con data: { valore: 30 } oppure { valore: "auto" }
    url: "http://192.168.1.50:8080/api/brightness?value={{ valore }}"
    method: POST
  tablet_foto_successiva:
    url: http://192.168.1.50:8080/api/slideshow/next
    method: POST
```

Gestione della ricarica interamente da Home Assistant (modalità *Disattivato* nell'app):

```yaml
automation:
  - alias: "Tablet: stop ricarica all'80%"
    trigger:
      - platform: numeric_state
        entity_id: sensor.tablet_batteria
        above: 79
    action:
      - service: switch.turn_off
        target: { entity_id: switch.presa_tablet }
  - alias: "Tablet: ricarica sotto il 40%"
    trigger:
      - platform: numeric_state
        entity_id: sensor.tablet_batteria
        below: 41
    action:
      - service: switch.turn_on
        target: { entity_id: switch.presa_tablet }
```

Idea: spegni lo schermo quando la casa è vuota e riaccendilo quando qualcuno rientra o il sensore di movimento
del corridoio rileva movimento, usando `rest_command.tablet_schermo_on/off`.

## Sviluppo

Progetto Android Studio (Kotlin, `minSdk 23`, nessuna dipendenza da Google Play Services).

Due varianti: **sideload** (APK distribuito da te, con aggiornamenti automatici) e **play** (Google Play,
senza auto-aggiornamento, vietato dalle regole dello Store).

```bash
./gradlew assembleSideloadDebug    # APK in app/build/outputs/apk/sideload/debug/
scripts/publish-update.sh          # firma e pubblica un aggiornamento (vedi UPDATES.md)
./gradlew testSideloadDebugUnitTest   # test (orari, Immich, log, novità)
```

Ogni push su `main` viene compilato da GitHub Actions (`.github/workflows/build.yml`).

**A ogni nuova versione** aggiungi in cima ad `app/src/main/assets/changelog.json` una voce con `version`,
`code` (uguali a `versionName`/`versionCode`), data e novità in italiano e inglese, e riportala in
[CHANGELOG.md](CHANGELOG.md): un test fallisce se la versione dell'app non ha le sue novità.
Per proporre un indirizzo e-mail quando l'utente invia il log, imposta `haframe.supportEmail` (in
`gradle.properties` o con `-P`) oppure la variabile `HAFRAME_SUPPORT_EMAIL` del repository per il workflow di rilascio.
Il server per caricare i log è in [server/log-worker](server/log-worker/README.md); il suo indirizzo va nella
variabile `HAFRAME_LOG_UPLOAD_URL` del repository (finisce nell'app e in `latest.json`, quindi si aggiorna anche
sui tablet già installati senza una nuova versione).
Per la pubblicazione sul Google Play Store vedi [PLAY_STORE.md](PLAY_STORE.md).

Struttura principale (`app/src/main/java/it/matcive/haframe/`):

- `MainActivity` – cornice, gesti, modalità foto/orologio/spento
- `SlideshowView` – transizioni ed effetto Ken Burns
- `BrowserApps` – browser e app kiosk installati, utilizzabili al posto del browser integrato
- `AppLanguage` – lingua dell'app (per aggiungerne una: `res/values-XX/strings.xml` + `res/xml/locales_config.xml`)
- `SetupActivity` – configurazione guidata: ricerca di Home Assistant via mDNS, prova di connessione, QR code
- `HomeAssistantActivity` – dashboard a schermo intero con ritorno automatico (anche aperta in automatico tra le foto)
- `SettingsActivity` – impostazioni su due livelli: le sezioni sono `PreferenceScreen` annidate in `res/xml/preferences.xml`
- `RemoteSettings` – impostazioni dalla pagina web, lette da `res/xml/preferences.xml` con gli stessi controlli del menu
- `LogUpload`, `CrashUpload` – caricamento del log sul server di assistenza (codice da comunicare), anche automatico dopo un crash
- `Privacy` – filtro GDPR applicato a ogni riga del log e al rapporto (nessun dato personale)
- `AppLog`, `Diagnostics` – registro su file (livello e conservazione configurabili) e rapporto da inviare o scaricare
- `Changelog` – novità di ogni versione da `assets/changelog.json`
- `Updater` – aggiornamenti: latest.json, verifica SHA-256, installazione (proprietario dispositivo, root o conferma)
- `Tls` – HTTPS con certificati radice moderni anche su Android 6
- `BrightnessController` – luminosità da sensore di luce, fotocamera o Home Assistant
- `HaWebView` – WebView persistente: precaricata in background e riusata a ogni apertura
- `FrameService` – servizio sempre attivo: server web, monitor batteria, allarmi
- `WebServer` – pagina di caricamento (`assets/index.html`) e API REST
- `ChargeController` – logica 40–80% con presa smart HA o root
- `ScreenController`, `Receivers` – spegnimento/accensione schermo e orari

## Licenza · License

HA Frame è software libero distribuito con licenza **GNU General Public License v3.0**: puoi usarlo, studiarlo,
modificarlo e ridistribuirlo, a condizione che anche le versioni modificate restino libere con la stessa licenza.
Testo completo in [LICENSE](LICENSE).

HA Frame is free software released under the **GNU GPL v3.0** – see [LICENSE](LICENSE).
Security issues: see [SECURITY.md](SECURITY.md). Not affiliated with the Home Assistant project.


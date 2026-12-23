# Aggiornamenti automatici (fuori dal Play Store)

La variante **sideload** di HA Frame controlla ogni 6 ore (e 2 minuti dopo l'avvio) un file `latest.json`
sulle Release di GitHub (o su un tuo spazio, es. Cloudflare R2), scarica la nuova versione, ne verifica l'integrità e la installa.
Dopo l'installazione Android riavvia l'app e la cornice si riapre da sola.

```
Release su GitHub (o bucket Cloudflare R2)
├── latest.json          ← il tablet legge solo questo
└── HAFrame-0.8.0.apk
```

## Sicurezza

- L'APK viene installato solo se: l'impronta **SHA-256** coincide con quella di `latest.json`, il **nome del
  pacchetto** è quello di HA Frame e il **numero di versione** è maggiore di quello installato.
- Android accetta l'aggiornamento solo se è firmato con **la stessa chiave** dell'app installata: anche chi
  riuscisse a modificare il bucket non potrebbe installare un'app diversa.
- Download solo in HTTPS (consigliato). L'app include i certificati radice moderni (Let's Encrypt,
  Google Trust Services, SSL.com) che Android 6 non conosce.

## La chiave di firma (importante)

Il file `haframe-release.p12` e le sue password sono **l'unico modo** per pubblicare aggiornamenti installabili
sui tablet: se li perdi, i tablet andranno disinstallati e reinstallati a mano.

- Conservali in un gestore di password o in un posto sicuro, **mai nel repository**.
- È la stessa chiave con cui sono stati firmati gli APK 0.1–0.5, quindi la 0.6.0 si installa sopra la versione
  attuale senza perdere impostazioni e foto.
- La variante Play Store usa una chiave diversa (vedi [PLAY_STORE.md](PLAY_STORE.md)).

## 1. Pubblicare con le Release di GitHub (predefinito)

L'app cerca gli aggiornamenti in
`https://github.com/MatCive/ha-frame/releases/latest/download/latest.json`
(impostato in `gradle.properties`, chiave `haframe.updateUrl`). Ogni Release contiene l'APK firmato e `latest.json`,
creati dal workflow `.github/workflows/release.yml`.

### Una volta: i secrets del repository

GitHub → repository → *Settings → Secrets and variables → Actions*:

| Tipo | Nome | Valore |
|---|---|---|
| Secret | `SIGNING_KEYSTORE_B64` | il file `haframe-release.p12` in base64 (vedi sotto) |
| Secret | `SIGNING_STORE_PASSWORD` | `storePassword` di `keystore.properties` |
| Secret | `SIGNING_KEY_PASSWORD` | `keyPassword` di `keystore.properties` |
| Variable | `SIGNING_KEY_ALIAS` | `haframe` (facoltativa, è il predefinito) |
| Variable | `SIGNING_CERT_SHA256` | `d3c3b064f23a66e7c37e16bcfc551ad0f17ab0525f65df22c35b6b9369273dbf` (facoltativa: blocca un rilascio firmato con la chiave sbagliata) |

Il base64 del keystore si ottiene con:

```bash
base64 -w0 haframe-release.p12 > haframe-release.p12.b64
```

(su macOS: `base64 -i haframe-release.p12 -o haframe-release.p12.b64`; su Windows PowerShell:
`[Convert]::ToBase64String([IO.File]::ReadAllBytes("haframe-release.p12")) | Out-File haframe-release.p12.b64`)

### Ogni versione

1. Aumenta `versionCode` e `versionName` in `app/build.gradle.kts` e porta la modifica su `main`.
2. **Dal sito GitHub** (il modo più semplice): *Releases → Draft a new release* → *Choose a tag* → scrivi `v0.8.1`
   (uguale a `versionName` con una `v` davanti) → *Create new tag on publish*, target `main` → scrivi le note
   (sono quelle mostrate sui tablet) → **Publish release**. Dopo qualche minuto il workflow allega APK e `latest.json`.

   Oppure **da terminale**:
   crea un tag **annotato** uguale a `versionName` con un `v` davanti (il messaggio del tag diventa la nota di rilascio):

```bash
git tag -a v0.8.1 -m "Correzioni e miglioramenti"
```

```bash
git push origin v0.8.1
```

Il workflow controlla che tag e versione coincidano, compila, verifica la firma e crea la Release.
I tablet la trovano entro 6 ore (o subito con *Verifica aggiornamenti*).

## 2. In alternativa: Cloudflare R2

Se preferisci un tuo spazio (es. un dominio personale):

1. Dashboard Cloudflare → **R2** → *Create bucket*, es. `haframe-updates`; nel bucket → *Settings* →
   **Public access** con un dominio personalizzato (o l'indirizzo r2.dev).
2. Crea un token API con permesso di scrittura su quel bucket.
3. Nel repository aggiungi i secrets `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID` e le variables `R2_BUCKET`
   (e se vuoi `R2_PREFIX`), più `HAFRAME_UPDATE_URL` con l'URL pubblico di `latest.json`: il workflow carica anche lì.

Da computer, senza GitHub Actions: `scripts/publish-update.sh` con le stesse variabili d'ambiente
(`DRY_RUN=1` prepara solo i file in `build/update/`).

## 3. Sul tablet

*Impostazioni → Aggiornamenti*:

| Voce | Descrizione |
|---|---|
| **Verifica aggiornamenti** | controlla subito; se c'è una versione nuova mostra le novità e il pulsante **Installa** |
| **Aggiornamenti automatici** | *Scarica e installa* (predefinito), *Solo avviso* oppure *Disattivati* |
| **Indirizzo aggiornamenti** | URL di `latest.json` (se in fase di build è stato impostato `HAFRAME_UPDATE_URL` è già compilato) |
| **Metodo di installazione** | mostra se l'installazione può avvenire senza conferma |

Anche Home Assistant può controllare e avviare gli aggiornamenti: `GET /api/update`, `POST /api/update/check`,
`POST /api/update/install` (con il PIN amministrazione se impostato).

### Installazione senza conferma

Android non permette a un'app normale di installare aggiornamenti senza che qualcuno tocchi **Installa**.
Senza le opzioni sotto, quando c'è un aggiornamento la cornice mostra in alto l'avviso
*“Aggiornamento disponibile · tocca per installare”*: un tocco e la conferma di sistema, poi fa tutto da sola.

Per un tablet dedicato puoi rendere gli aggiornamenti **completamente automatici**:

**Proprietario del dispositivo (consigliato, senza root)**

1. Rimuovi tutti gli account dal tablet (*Impostazioni → Account*); potrai aggiungerli di nuovo dopo.
2. Attiva il *debug USB* (*Opzioni sviluppatore*) e collega il tablet a un computer con `adb`.
3. Esegui:

```bash
adb shell dpm set-device-owner it.matcive.haframe/.AdminReceiver
```

Da quel momento gli aggiornamenti si installano in silenzio. Per disinstallare HA Frame in futuro usa prima
*Impostazioni → Aggiornamenti → Rimuovi proprietario dispositivo*.

**Root**: attiva *Installa con root*; l'app usa `pm install` tramite `su`.

Se un aggiornamento silenzioso arriva mentre la dashboard di Home Assistant è aperta, l'installazione aspetta il controllo successivo.

### Tablet con versioni precedenti

- **0.8.0 e successive** hanno già l'indirizzo delle Release di GitHub: si aggiornano da sole.
- **0.6.x–0.7.x** sanno aggiornarsi ma non hanno un indirizzo predefinito: installa a mano la 0.8.0 una volta
  (si installa sopra, mantenendo foto e impostazioni), oppure scrivi l'indirizzo sopra in
  *Impostazioni → Aggiornamenti → Indirizzo aggiornamenti*.
- **0.5.x e precedenti** non hanno l'aggiornamento automatico: installa a mano la 0.8.0.

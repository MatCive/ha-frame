# Aggiornamenti automatici (fuori dal Play Store)

La variante **sideload** di HA Frame controlla ogni 6 ore (e 2 minuti dopo l'avvio) un file `latest.json`
su un tuo spazio pubblico, scarica la nuova versione, ne verifica l'integrità e la installa.
Dopo l'installazione Android riavvia l'app e la cornice si riapre da sola.

```
Cloudflare R2 (bucket pubblico)
└── haframe/
    ├── latest.json          ← il tablet legge solo questo
    └── HAFrame-0.6.0.apk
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
- Per la variante Play Store si userà una chiave diversa (Play App Signing).

## 1. Preparare Cloudflare R2 (una volta)

1. Dashboard Cloudflare → **R2** → *Create bucket*, es. `haframe-updates`.
2. Nel bucket → *Settings* → **Public access**:
   - meglio un **dominio personalizzato** (es. `updates.tuodominio.it`, se il dominio è già su Cloudflare), oppure
   - l'indirizzo **r2.dev** (comodo, ma Cloudflare lo limita e lo sconsiglia per uso continuativo).
3. *Manage API tokens* → **Create API token** con permesso *Object Read & Write* solo su quel bucket
   (oppure un token account con *Workers R2 Storage: Edit*). Annota token e **Account ID**.

L'URL da mettere nell'app sarà, ad esempio: `https://updates.tuodominio.it/haframe/latest.json`.

## 2. Pubblicare una versione

1. Aumenta `versionCode` e `versionName` in `app/build.gradle.kts`.
2. Dal computer (serve Node.js) con `keystore.properties` nella cartella del progetto:

```bash
export CLOUDFLARE_API_TOKEN=...
export CLOUDFLARE_ACCOUNT_ID=...
export R2_BUCKET=haframe-updates
export HAFRAME_UPDATE_URL=https://updates.tuodominio.it/haframe/latest.json
export NOTES_IT="Novità di questa versione"
export NOTES_EN="What's new in this version"
scripts/publish-update.sh
```

Con `DRY_RUN=1` lo script prepara i file in `build/update/` senza caricarli.

### Oppure automaticamente con GitHub Actions

Imposta una volta i *secrets* e le *variables* elencati in `.github/workflows/release.yml`, poi per ogni versione:

```bash
git tag v0.6.0
```

```bash
git push origin v0.6.0
```

Il workflow compila, firma, carica su R2 e allega l'APK alla release di GitHub.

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

### Prima installazione della 0.6.0

Le versioni fino alla 0.5.0 non contengono l'aggiornamento automatico: la **0.6.0 va installata a mano una volta**
(si installa sopra la 0.5.0 mantenendo impostazioni e foto). Dalla 0.6.0 in poi gli aggiornamenti arrivano da soli.

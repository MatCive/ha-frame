#!/usr/bin/env bash
# Prepara (e facoltativamente carica su Cloudflare R2) una nuova versione di HA Frame (variante sideload).
#
# Produce in build/update/:
#   HAFrame-<versione>.apk   firmato con la chiave di rilascio (keystore.properties)
#   latest.json              manifest letto dai tablet per gli aggiornamenti automatici
#
# Variabili d'ambiente (tutte facoltative):
#   HAFRAME_UPDATE_URL     URL di latest.json da inserire nell'app (predefinito: gradle.properties)
#   HAFRAME_SUPPORT_EMAIL  indirizzo proposto quando l'utente invia il log dal tablet (predefinito: nessuno)
#   HAFRAME_LOG_UPLOAD_URL server che riceve i log caricati dal tablet (server/log-worker), es.
#                          https://haframe-log.<account>.workers.dev; finisce nell'app e in latest.json
#   APK_BASE_URL           se impostato, latest.json contiene l'URL completo dell'APK (APK_BASE_URL + nome file),
#                          es. https://github.com/OWNER/REPO/releases/download/v0.8.0/  (usato dal workflow di rilascio)
#   NOTES_IT / NOTES_EN    note di rilascio
#   EXPECTED_CERT_SHA256   impronta del certificato di firma attesa: se diversa lo script si ferma
#   Cloudflare R2 (solo se si vuole caricare lì): R2_BUCKET, R2_PREFIX (predefinito haframe),
#                          CLOUDFLARE_API_TOKEN, CLOUDFLARE_ACCOUNT_ID
#   DRY_RUN=1              non carica nulla
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f keystore.properties ] || { echo "Manca keystore.properties (chiave di rilascio)"; exit 1; }

GRADLE_ARGS=()
[ -n "${HAFRAME_UPDATE_URL:-}" ] && GRADLE_ARGS+=("-Phaframe.updateUrl=$HAFRAME_UPDATE_URL")
[ -n "${HAFRAME_SUPPORT_EMAIL:-}" ] && GRADLE_ARGS+=("-Phaframe.supportEmail=$HAFRAME_SUPPORT_EMAIL")
LOG_URL="${HAFRAME_LOG_UPLOAD_URL:-}"; LOG_URL="${LOG_URL%/}"
if [ -n "$LOG_URL" ] && [[ "$LOG_URL" != https://* ]]; then echo "HAFRAME_LOG_UPLOAD_URL deve iniziare con https://"; exit 1; fi
[ -n "$LOG_URL" ] && GRADLE_ARGS+=("-Phaframe.logUploadUrl=$LOG_URL")
./gradlew --no-daemon -q "${GRADLE_ARGS[@]}" assembleSideloadRelease

OUT=app/build/outputs/apk/sideload/release
read -r CODE NAME < <(python3 -c '
import json,sys
m=json.load(open(sys.argv[1]))["elements"][0]
print(m["versionCode"], m["versionName"])' "$OUT/output-metadata.json")

DIST=build/update
rm -rf "$DIST" && mkdir -p "$DIST"
APK="HAFrame-$NAME.apk"
cp "$OUT/app-sideload-release.apk" "$DIST/$APK"

# Controllo di sicurezza: un APK firmato con un'altra chiave non si installerebbe sopra quello dei tablet.
if [ -n "${EXPECTED_CERT_SHA256:-}" ]; then
  SIGNER=$(ls -d "${ANDROID_HOME:-${ANDROID_SDK_ROOT:-/opt/android-sdk}}"/build-tools/*/ | sort -V | tail -1)apksigner
  CERT=$("$SIGNER" verify --print-certs "$DIST/$APK" | sed -n 's/.*certificate SHA-256 digest: //p' | head -1)
  WANT=$(echo "$EXPECTED_CERT_SHA256" | tr -d ': ' | tr 'A-F' 'a-f')
  [ "$CERT" = "$WANT" ] || { echo "ERRORE: APK firmato con $CERT, atteso $WANT"; exit 1; }
  echo "Firma verificata ($CERT)"
fi

SHA=$(sha256sum "$DIST/$APK" | cut -d' ' -f1)
SIZE=$(stat -c %s "$DIST/$APK")
APK_REF="${APK_BASE_URL:+${APK_BASE_URL%/}/}$APK"

python3 - "$DIST/latest.json" "$CODE" "$NAME" "$APK_REF" "$SHA" "$SIZE" "$LOG_URL" <<'PY'
import json, os, sys, datetime
path, code, name, apk, sha, size, log_url = sys.argv[1:]
json.dump({
    # Letto da tutti i tablet a ogni controllo: cambiando la variabile e ripubblicando latest.json
    # il nuovo indirizzo arriva anche senza aggiornare l'app (vuoto = funzione nascosta).
    "logUploadUrl": log_url,
    "versionCode": int(code),
    "versionName": name,
    "apk": apk,
    "sha256": sha,
    "size": int(size),
    "minSdk": 23,
    "published": datetime.date.today().isoformat(),
    "notes": {"it": os.environ.get("NOTES_IT", ""), "en": os.environ.get("NOTES_EN", "")},
}, open(path, "w"), indent=2, ensure_ascii=False)
PY

echo "Versione $NAME ($CODE) · sha256 $SHA"
cat "$DIST/latest.json"; echo
[ -n "${GITHUB_OUTPUT:-}" ] && { echo "version=$NAME"; echo "apk=$DIST/$APK"; } >> "$GITHUB_OUTPUT"

if [ "${DRY_RUN:-0}" = "1" ]; then echo "DRY_RUN: niente caricato. File in $DIST"; exit 0; fi
if [ -z "${R2_BUCKET:-}" ]; then echo "R2 non configurato: file pronti in $DIST"; exit 0; fi

: "${CLOUDFLARE_API_TOKEN:?serve CLOUDFLARE_API_TOKEN}"
: "${CLOUDFLARE_ACCOUNT_ID:?serve CLOUDFLARE_ACCOUNT_ID}"
PREFIX="${R2_PREFIX:-haframe}"
WRANGLER="npx --yes wrangler@4"
# Prima l'APK, poi latest.json: i tablet non vedono mai un manifest che punta a un file mancante.
$WRANGLER r2 object put "$R2_BUCKET/$PREFIX/$APK" --file "$DIST/$APK" --remote \
  --content-type application/vnd.android.package-archive
$WRANGLER r2 object put "$R2_BUCKET/$PREFIX/latest.json" --file "$DIST/latest.json" --remote \
  --content-type application/json --cache-control "no-cache, max-age=0"
echo "Pubblicato su R2: $PREFIX/latest.json → $APK"

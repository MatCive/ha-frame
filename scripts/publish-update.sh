#!/usr/bin/env bash
# Pubblica una nuova versione di HA Frame (variante sideload) su Cloudflare R2.
#
# Requisiti:
#   - keystore.properties con la chiave di rilascio (la STESSA dell'app installata sui tablet)
#   - Node.js (per npx wrangler)
#   - variabili d'ambiente:
#       CLOUDFLARE_API_TOKEN   token con permesso "Workers R2 Storage: Edit"
#       CLOUDFLARE_ACCOUNT_ID  ID dell'account Cloudflare
#       R2_BUCKET              nome del bucket (es. haframe-updates)
#       R2_PREFIX              cartella nel bucket (predefinito: haframe)
#       NOTES_IT / NOTES_EN    note di rilascio (facoltative)
#       HAFRAME_UPDATE_URL     URL pubblico di latest.json, inserito nell'app come predefinito (facoltativo)
#
# Uso:  scripts/publish-update.sh            (compila e pubblica)
#       DRY_RUN=1 scripts/publish-update.sh  (compila e prepara i file senza caricarli)
set -euo pipefail
cd "$(dirname "$0")/.."

[ -f keystore.properties ] || { echo "Manca keystore.properties (chiave di rilascio)"; exit 1; }
PREFIX="${R2_PREFIX:-haframe}"

GRADLE_ARGS=()
[ -n "${HAFRAME_UPDATE_URL:-}" ] && GRADLE_ARGS+=("-Phaframe.updateUrl=$HAFRAME_UPDATE_URL")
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
SHA=$(sha256sum "$DIST/$APK" | cut -d' ' -f1)
SIZE=$(stat -c %s "$DIST/$APK")

python3 - "$DIST/latest.json" "$CODE" "$NAME" "$APK" "$SHA" "$SIZE" <<'PY'
import json, os, sys, datetime
path, code, name, apk, sha, size = sys.argv[1:]
json.dump({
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
cat "$DIST/latest.json"

if [ "${DRY_RUN:-0}" = "1" ]; then echo "DRY_RUN: niente caricato. File in $DIST"; exit 0; fi
: "${CLOUDFLARE_API_TOKEN:?serve CLOUDFLARE_API_TOKEN}"
: "${CLOUDFLARE_ACCOUNT_ID:?serve CLOUDFLARE_ACCOUNT_ID}"
: "${R2_BUCKET:?serve R2_BUCKET}"

WRANGLER="npx --yes wrangler@4"
# Prima l'APK, poi latest.json: i tablet non vedono mai un manifest che punta a un file mancante.
$WRANGLER r2 object put "$R2_BUCKET/$PREFIX/$APK" --file "$DIST/$APK" --remote \
  --content-type application/vnd.android.package-archive
$WRANGLER r2 object put "$R2_BUCKET/$PREFIX/latest.json" --file "$DIST/latest.json" --remote \
  --content-type application/json --cache-control "no-cache, max-age=0"
echo "Pubblicato: $PREFIX/latest.json → $APK"

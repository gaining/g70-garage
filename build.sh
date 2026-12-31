#!/usr/bin/env bash
# Build the G70 Trouble Codes app and its NEMESIS package: dist/g70-garage-<version>.zip
set -euo pipefail

ROOT=$(cd "$(dirname "$0")" && pwd)
VERSION=3.8.0
VERSION_CODE=19
CHANGELOG="G70 code help, oil change read from the car, calmer warnings"

SDK=${ANDROID_SDK:-$HOME/Android/Sdk}
BT=${BUILD_TOOLS:-$SDK/build-tools/35.0.1}
JAR=$SDK/platforms/android-35/android.jar
JAVAC=(java -m jdk.compiler/com.sun.tools.javac.Main)
KEYSTORE=${OBD_KEYSTORE:-$ROOT/keystore/obd.jks}
KS_PASS=${OBD_KS_PASS:-g70obd}

OUT=$ROOT/build
rm -rf "$OUT/pkg" "$OUT/app"
mkdir -p "$OUT/pkg/app" "$OUT/pkg/svc" "$OUT/pkg/scripts" "$OUT/app/gen" "$OUT/app/classes" "$OUT/app/dex" "$ROOT/dist"

echo "== app"
python3 "$ROOT/tools/make_icon.py" "$ROOT/app/res" "$OUT/pkg/icon.png"
"$BT/aapt2" compile --dir "$ROOT/app/res" -o "$OUT/app/res.zip"
"$BT/aapt2" link -o "$OUT/app/base.apk" -I "$JAR" \
    --manifest "$ROOT/app/AndroidManifest.xml" \
    --min-sdk-version 19 --target-sdk-version 28 \
    --version-code "$VERSION_CODE" --version-name "$VERSION" \
    -A "$ROOT/app/assets" --java "$OUT/app/gen" "$OUT/app/res.zip"
mapfile -t SOURCES < <(find "$ROOT/app/src" "$OUT/app/gen" -name '*.java')
"${JAVAC[@]}" -source 8 -target 8 -bootclasspath "$JAR" -Xlint:-options \
    -encoding UTF-8 -d "$OUT/app/classes" "${SOURCES[@]}"
mapfile -t CLASSES < <(find "$OUT/app/classes" -name '*.class')
"$BT/d8" --release --min-api 19 --lib "$JAR" --output "$OUT/app/dex" "${CLASSES[@]}"
python3 - "$OUT/app/base.apk" "$OUT/app/dex/classes.dex" "$OUT/app/unsigned.apk" <<'PY'
import shutil, sys, zipfile
base, dex, out = sys.argv[1:]
shutil.copy(base, out)
with zipfile.ZipFile(out, "a", zipfile.ZIP_DEFLATED) as z:
    z.write(dex, "classes.dex")
PY
"$BT/zipalign" -f -p 4 "$OUT/app/unsigned.apk" "$OUT/app/aligned.apk"
if [ ! -f "$KEYSTORE" ]; then
    echo "== new signing key: $KEYSTORE (keep it: updates must use the same key)"
    mkdir -p "$(dirname "$KEYSTORE")"
    keytool -genkeypair -keystore "$KEYSTORE" -storepass "$KS_PASS" -keypass "$KS_PASS" \
        -alias obd -keyalg RSA -keysize 2048 -validity 10000 \
        -dname "CN=G70 OBD Scanner" >/dev/null
fi
"$BT/apksigner" sign --ks "$KEYSTORE" --ks-pass "pass:$KS_PASS" --ks-key-alias obd \
    --min-sdk-version 19 --v4-signing-enabled false \
    --out "$OUT/pkg/app/TroubleCodes.apk" "$OUT/app/aligned.apk"
"$BT/apksigner" verify --min-sdk-version 19 "$OUT/pkg/app/TroubleCodes.apk"

echo "== NEMESIS package"
sed -e "s/@VERSION@/$VERSION/" -e "s/@CHANGELOG@/$CHANGELOG/" \
    "$ROOT/package/NEMESIS.data.in" > "$OUT/pkg/NEMESIS.data"
cp "$ROOT"/package/svc/*.sh "$OUT/pkg/svc/"
cp "$ROOT/package/scripts/preun.sh" "$OUT/pkg/scripts/"
python3 - "$OUT/pkg" "$ROOT/dist/g70-garage-$VERSION.zip" <<'PY'
import os, re, sys, zipfile
src, out = sys.argv[1:]
data = open(os.path.join(src, "NEMESIS.data"), encoding="utf-8").read()
for key, limit in {"short-desc": 64, "detailed-desc": 256, "changelog": 64}.items():
    m = re.search(r'^%s="?(.*?)"?$' % re.escape(key), data, re.M)
    assert m and len(m.group(1)) <= limit, "%s too long or missing" % key
with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(src):
        for name in sorted(files):
            path = os.path.join(base, name)
            arc = os.path.relpath(path, src)
            info = zipfile.ZipInfo.from_file(path, arc)
            if arc.startswith(("svc/", "scripts/")):
                info.external_attr = 0o100755 << 16
            with open(path, "rb") as f:
                z.writestr(info, f.read(), zipfile.ZIP_DEFLATED)
print(out)
PY

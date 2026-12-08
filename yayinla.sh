#!/usr/bin/env bash
# Yeni sürümü derler, imzalar ve yayınlar: telefondaki Çıktı (APK + guncelleme.json) ve bilgisayardaki
# Çıktı (bilgisayar/Cikti.exe + surum.txt). İkisinin sürüm numarası hep aynıdır (versionName).
#
# Önce: app/build.gradle.kts içinde versionCode'u 1 artır, versionName'i yükselt;
#       surum-notlari.txt'ye bu sürümün notlarını yaz (her satır bir madde).
# Gerekenler: ANDROID_HOME, gizli imza deposu ../cikti-anahtar (ya da ANAHTAR_DIZINI).
# İsteğe bağlı: COMMIT_EKI (commit mesajının sonuna eklenecek satırlar).
set -euo pipefail
cd "$(dirname "$0")"

ANAHTAR_DIZINI="$(cd "${ANAHTAR_DIZINI:-../cikti-anahtar}" && pwd)"
BEKLENEN_SERTIFIKA="95ef20a61a9f40036d1a23f5804087dfc1afe1ce0e119d2c172a777569ba7b93"
[ -f "$ANAHTAR_DIZINI/imza.properties" ] || { echo "İmza anahtarı yok: $ANAHTAR_DIZINI (TheBurzzz/cikti-anahtar)"; exit 1; }
[ -n "${ANDROID_HOME:-}" ] || { echo "ANDROID_HOME ayarlı değil (araclar/sdk-kur.sh)"; exit 1; }

# Projeye girmeyen imza.properties: anahtarın tam yolunu yaz.
sed "s#^storeFile=.*#storeFile=$ANAHTAR_DIZINI/cikti.jks#" "$ANAHTAR_DIZINI/imza.properties" > imza.properties
echo "sdk.dir=$ANDROID_HOME" > local.properties

SURUM=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts)
KOD=$(sed -n 's/.*versionCode = \([0-9]*\).*/\1/p' app/build.gradle.kts)
ESKI_KOD=$(python3 -c 'import json;print(json.load(open("guncelleme.json"))["kod"])' 2>/dev/null || echo 0)
[ "$KOD" -gt "$ESKI_KOD" ] || { echo "versionCode ($KOD) yayındakinden ($ESKI_KOD) büyük olmalı"; exit 1; }

# Bilgisayardaki Çıktı aynı sürüm numarasıyla.
sed -i "s/const string Surum = \"[0-9.]*\"/const string Surum = \"$SURUM\"/" bilgisayar/src/Program.cs
sed -i "s#<Version>[0-9.]*</Version>#<Version>$SURUM</Version>#" bilgisayar/Cikti.csproj
./bilgisayar/yayinla.sh

./gradlew --no-daemon -q clean testDebugUnitTest assembleRelease

APK=app/build/outputs/apk/release/app-release.apk
SERTIFIKA=$("$ANDROID_HOME"/build-tools/35.0.0/apksigner verify --print-certs "$APK" | sed -n 's/.*SHA-256 digest: //p' | head -1)
[ "$SERTIFIKA" = "$BEKLENEN_SERTIFIKA" ] || { echo "APK yanlış anahtarla imzalanmış: $SERTIFIKA"; exit 1; }

git rm -q --ignore-unmatch 'apk/*.apk'
mkdir -p apk
HEDEF="apk/Cikti-v$SURUM.apk"
cp "$APK" "$HEDEF"

python3 - "$SURUM" "$KOD" "$HEDEF" <<'PY'
import hashlib, json, os, sys
surum, kod, apk = sys.argv[1], int(sys.argv[2]), sys.argv[3]
notlar = [s.strip() for s in open("surum-notlari.txt", encoding="utf-8") if s.strip()]
veri = open(apk, "rb").read()
json.dump({
    "surum": surum,
    "kod": kod,
    "apk": apk,
    "boyut": len(veri),
    "sha256": hashlib.sha256(veri).hexdigest(),
    "notlar": notlar,
}, open("guncelleme.json", "w", encoding="utf-8"), ensure_ascii=False, indent=2)
open("guncelleme.json", "a").write("\n")
PY

git add -A
MESAJ="Çıktı $SURUM"
[ -n "${COMMIT_EKI:-}" ] && MESAJ="$MESAJ"$'\n\n'"$COMMIT_EKI"
git -c user.name="${GIT_AUTHOR_NAME:-Claude}" -c user.email="${GIT_AUTHOR_EMAIL:-noreply@anthropic.com}" commit -q -m "$MESAJ"
git push -q origin HEAD:main
echo "Yayınlandı: Çıktı $SURUM (kod $KOD)"

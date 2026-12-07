#!/usr/bin/env bash
# Çıktı Alıcı'yı (Windows) derleyip depoya koyar: CiktiAlici.exe + surum.txt.
# Bilgisayardaki program surum.txt'ye bakarak kendini günceller.
#
# Önce: src/Program.cs'teki Surum ile CiktiAlici.csproj'daki <Version>'ı yükselt,
#       surum-notlari.txt'ye bu sürümün notlarını yaz (her satır bir madde).
# Sonra commit + push (ya da telefon sürümüyle birlikte ../yayinla.sh).
set -euo pipefail
cd "$(dirname "$0")"

DOTNET="${DOTNET:-$(command -v dotnet || echo /home/claude/dotnet/dotnet)}"
SURUM=$(sed -n 's/.*const string Surum = "\([0-9.]*\)".*/\1/p' src/Program.cs)
grep -q "<Version>$SURUM</Version>" CiktiAlici.csproj || { echo "CiktiAlici.csproj'daki sürüm $SURUM değil"; exit 1; }

"$DOTNET" build -c Release -nologo -v q
( cd test && "$DOTNET" build -nologo -v q && "$DOTNET" bin/Debug/net8.0/Deneme.dll vektor /tmp/cikti-vektor-cs.json )

cp bin/Release/net48/CiktiAlici.exe CiktiAlici.exe
NOTLAR=$(grep -v '^[[:space:]]*$' surum-notlari.txt | paste -sd'·' - | sed 's/·/ · /g')
printf 'surum=%s\nboyut=%s\nsha256=%s\nnotlar=%s\n' \
    "$SURUM" "$(stat -c %s CiktiAlici.exe)" "$(sha256sum CiktiAlici.exe | cut -d' ' -f1)" "$NOTLAR" > surum.txt
cat surum.txt

#!/usr/bin/env bash
# Bilgisayardaki Çıktı'yı (Windows) derleyip depoya koyar: Cikti.exe + surum.txt.
# Program surum.txt'ye bakarak kendini günceller (iş yokken, kendiliğinden).
# CiktiAlici.exe: 1.0.0 (eski adı "Çıktı Alıcı") güncellemeyi bu adresten indirir; aynı dosyanın kopyasıdır.
#
# Önce: src/Program.cs'teki Surum ile Cikti.csproj'daki <Version>'ı yükselt,
#       surum-notlari.txt'ye bu sürümün notlarını yaz (her satır bir madde).
# Sonra commit + push (ya da telefon sürümüyle birlikte ../yayinla.sh).
set -euo pipefail
cd "$(dirname "$0")"

DOTNET="${DOTNET:-$(command -v dotnet || echo /home/claude/dotnet/dotnet)}"
SURUM=$(sed -n 's/.*const string Surum = "\([0-9.]*\)".*/\1/p' src/Program.cs)
grep -q "<Version>$SURUM</Version>" Cikti.csproj || { echo "Cikti.csproj'daki sürüm $SURUM değil"; exit 1; }

"$DOTNET" build -c Release -nologo -v q
( cd test && "$DOTNET" build -nologo -v q && "$DOTNET" bin/Debug/net8.0/Deneme.dll vektor /tmp/cikti-vektor-cs.json )

cp bin/Release/net48/Cikti.exe Cikti.exe
cp Cikti.exe CiktiAlici.exe
NOTLAR=$(grep -v '^[[:space:]]*$' surum-notlari.txt | sed ':a;N;$!ba;s/\n/ · /g')
printf 'surum=%s\nboyut=%s\nsha256=%s\nnotlar=%s\n' \
    "$SURUM" "$(stat -c %s Cikti.exe)" "$(sha256sum Cikti.exe | cut -d' ' -f1)" "$NOTLAR" > surum.txt
cat surum.txt

# Çıktı: geliştirme notları

Android uygulaması (Kotlin + Jetpack Compose). Paket `com.cikti.app`, minSdk 29, targetSdk 35.
PDF/resim sayfalarını dikey A4'e oturtup (yatay sayfaları 90° döndürerek) yazıcıya IPP ile gönderir.

## Kurallar

- Arayüz metinleri Türkçe, kısa ve sade. Uzun açıklama metinleri ekleme.
- Arka planda servis, zamanlanmış iş ya da bildirim yok; uygulama yalnızca açıkken çalışır (pil).
- Bu depo herkese açık: kişisel bilgi, şifre ya da anahtar ekleme.

## Yapı

- `belge/`: dosyaları açma (`BelgeYukleyici`), kâğıda yerleşim (`Yerlesim`, saf Kotlin), çizim (`SayfaCizimi`).
  PdfRenderer tek sayfa açabildiği için her çizim `Cizim.dispatcher` üzerinde ve `Cizim.kilit` ile yapılır.
- `yazici/`: IPP kodlayıcı/çözücü (`Ipp.kt`), PWG Raster (`PwgRaster.kt`), istemci (`IppIstemci`),
  yazıcı bulma (`YaziciBulucu`, NSD `_ipp._tcp`), iş akışı (`Yazdirici`), telefonun yazdırma ekranı yedeği (`SistemYazdirma`).
- `kopru/` + `yazici/BilgisayarYolu.kt`: iş bilgisayarı yolu (telefon yazıcının Wi-Fi'ında değilken). `Yazdirici`
  bilgisayar eşleşmişse ve telefon yazıcının alt ağında değilse (ya da yazıcıya ulaşılamazsa) bu yolu seçer.
- `bilgisayar/`: Windows programı **Çıktı Alıcı** (C#, .NET Framework 4.8, WinForms, C# 7.3). `src/Kopru/*` telefondaki
  `kopru/` ile aynı kuralları kullanır; birini değiştirirsen ötekini de değiştir.
- `guncelleme/`: `guncelleme.json` denetimi, indirme + SHA-256 doğrulama, PackageInstaller ile kurulum.
- `ui/`: Compose ekranları. Durum `AnaModel`'de.

## Derleme

1. Android SDK: `araclar/sdk-kur.sh ~/android-sdk` ve `export ANDROID_HOME=~/android-sdk`.
2. Testler: `./gradlew testDebugUnitTest` (Maven 429 verirse `--max-workers=1` ile tekrar dene).

## Bilgisayar yolu (protokol)

- QR: `CIKTI1:<32 bayt gizli, base64url>`. Türetmeler HMAC-SHA256(gizli, ...): `cikti-konu` → konu `ck-` + base32[0:26]
  (cevaplar `konu-y`), `cikti-sifre` → AES-256-CBC anahtarı, `cikti-dogrulama` → HMAC anahtarı.
- Zarf: `01 | IV16 | AES-CBC-PKCS7 | HMAC-SHA256(önceki her şey)`. Paket: 4 bayt BE başlık uzunluğu + JSON başlık + her parça (4 bayt uzunluk + veri).
- Telefon → `konu`: `yokla`, `iptal` (base64 metin), `parca` (ek, `is.ck`). İş paketi (`tur: is`, sayfalar JPEG) 2.000.000
  baytlık dilimlere bölünür, her dilim ayrı zarf. Bilgisayar → `konu-y`: `cevap` (`hazir`/`yazdirildi`/`hata`/`eski`).
- ntfy.sh ücretsiz sınırları (IP başına): günde 250 mesaj, ek başına 2 MiB, 3 saatte toplam 20 MiB ek, istek kovası 60 (5 sn'de 1).
  Telefon cevabı akışla bekler (yoklama döngüsü yok); `since` sunucunun yayın zamanından alınır. Bilgisayar iş yaşını
  sunucu saatine göre hesaplar (`open`/`keepalive` olayları), 180 sn'den eski işi basmaz, iptal için 1,5 sn bekler.
- Denemeler: `KopruTest` (C# vektörleriyle uyum), `bilgisayar/test` (`Deneme vektor|dogrula|alici`). Uçtan uca:
  `dotnet bilgisayar/test/bin/Debug/net8.0/Deneme.dll alici GIZLI 300 /tmp/cikti [sunucu]` çalışırken
  `CIKTI_NTFY=https://ntfy.sh CIKTI_GIZLI=GIZLI ./gradlew cleanTestDebugUnitTest testDebugUnitTest --tests '*KopruCanliTest'`.
- .NET 8 SDK: `/home/claude/dotnet` (yoksa Microsoft'un dotnet-install.sh betiğiyle kur). `bilgisayar/yayinla.sh`
  exe'yi derleyip `bilgisayar/CiktiAlici.exe` + `surum.txt`'yi yazar (program bundan kendini günceller):
  önce `src/Program.cs` Surum'u, `CiktiAlici.csproj` Version'ı ve `bilgisayar/surum-notlari.txt`'yi güncelle.

## Yayınlama (telefona güncelleme gönderme)

1. Gizli imza deposunu bu deponun yanına klonla: `TheBurzzz/cikti-anahtar` → `../cikti-anahtar`.
   Her sürüm bu anahtarla imzalanmalı; ASLA yeni anahtar üretme (telefondaki uygulama güncellenemez olur).
2. `app/build.gradle.kts`: `versionCode` +1, `versionName` yükselt.
3. `surum-notlari.txt`: bu sürümün notları (her satır bir madde, kısa).
4. `./yayinla.sh`: test + imzalı derleme, sertifika kontrolü, `apk/Cikti-vX.Y.apk` ve `guncelleme.json` güncellenir, commit + push.

Uygulama açılışta `https://raw.githubusercontent.com/TheBurzzz/cikti/main/guncelleme.json`'a bakar ve `kod` büyükse güncelleme önerir.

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
- `guncelleme/`: `guncelleme.json` denetimi, indirme + SHA-256 doğrulama, PackageInstaller ile kurulum.
- `ui/`: Compose ekranları. Durum `AnaModel`'de.

## Derleme

1. Android SDK: `araclar/sdk-kur.sh ~/android-sdk` ve `export ANDROID_HOME=~/android-sdk`.
2. Testler: `./gradlew testDebugUnitTest` (Maven 429 verirse `--max-workers=1` ile tekrar dene).

## Yayınlama (telefona güncelleme gönderme)

1. Gizli imza deposunu bu deponun yanına klonla: `TheBurzzz/cikti-anahtar` → `../cikti-anahtar`.
   Her sürüm bu anahtarla imzalanmalı; ASLA yeni anahtar üretme (telefondaki uygulama güncellenemez olur).
2. `app/build.gradle.kts`: `versionCode` +1, `versionName` yükselt.
3. `surum-notlari.txt`: bu sürümün notları (her satır bir madde, kısa).
4. `./yayinla.sh`: test + imzalı derleme, sertifika kontrolü, `apk/Cikti-vX.Y.apk` ve `guncelleme.json` güncellenir, commit + push.

Uygulama açılışta `https://raw.githubusercontent.com/TheBurzzz/cikti/main/guncelleme.json`'a bakar ve `kod` büyükse güncelleme önerir.

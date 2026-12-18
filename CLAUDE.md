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
- `bilgisayar/`: Windows programı, adı telefondaki gibi **Çıktı** (`Cikti.exe`; C#, .NET Framework 4.8, WinForms, C# 7.3).
  `src/Kopru/*` telefondaki `kopru/` ile aynı kuralları kullanır; birini değiştirirsen ötekini de değiştir.
  1.0.0'ın adı "Çıktı Alıcı" idi (`CiktiAlici.exe`, `%LOCALAPPDATA%\Programs\CiktiAlici`, `%APPDATA%\CiktiAlici`):
  1.1.0 kurulumu, ayarları (eşleştirme) ve kısayolları yeni adlara taşır. Tek kopya ve komut olayının adları
  (`Local\CiktiAlici_*`) bilerek değişmedi. `bilgisayar/CiktiAlici.exe`, 1.0.0'ın güncelleyicisi o adresten
  indirdiği için `Cikti.exe`'nin kopyası olarak durur. Program iş yokken kendiliğinden güncellenir (2 saatte bir bakar).
  İş takibi (2.0): `src/YaziciIzleme.cs`: `WindowsIsIzleyici` (winspool EnumJobs/GetPrinter; iş, benzersiz belge adıyla
  "Çıktı - ad · HH:mm:ss" bulunur), `IsTakibi` (değişiklik art arda 2 okumada sayılır; kuyrukta silinirken görülen iş yarım,
  görülmeden kaybolan iş basılmış; max(120 sn, sayfa×30 sn) kıpırdamazsa "ilerlemiyor"; "kapalı" ve "ilerlemiyor" sayfa
  kaybı sayılmaz), `SayfaAraligi`. `Alici.IzlemeyiBaslat` 1,5 sn'de bir okur (en çok 60 dk), balon `Baglam.IsGuncelle`'de.
  Listede işe tıklayınca `Arayuz/TekrarYazdir.cs`: sayfalar küçük görselleriyle (`SayfaKutusu.KucukUret`, basıldığı gibi,
  arka planda), tıklayınca seçilir (sayfalar 3 saat / 60 MB tutulur, `Alici.TekrarYazdir`). Pencereler Linux'ta Mono +
  Xvfb ile görülebilir (Mono'da `DeviceDpi` yok: kopyada sayıyla değiştir, eksik sınıflar için küçük taslaklar yaz).
- `tarama/` + `ui/Tarama.kt`: Tara → müşteri/grup klasörüne PDF (OneDrive) + yazdır. Müşteri listeden seçilir
  (`TaramaModeli.EN_COK_KULLANILAN` en üstte, kalanlar alfabetik), grup açılışta boş gelir. Yazılan grup adında ya da aynı
  kökte numaralı (`SIRENA2`, `SIRENA 3`; `tarama/GrupAdi.kt`, numara 1–20, sondaki tarih atılır) klasör varsa tarama
  düğmesi kapanır, `GrupSecimKarti` sorar: var olana ekle ya da `GrupAdi.yeniAd` (kökün sonraki numarası). Listeden seçilen
  grup ya da aynı grupta bekleyen model varsa sorulmaz. Klasörlerin PDF sayısı/son tarihi `Ayarlar.klasorBilgileri`'nde.
  Bir grubun modelleri taranıp
  adlandırılarak `files/taramalar/` içinde birikir (`TaramaDeposu`); en sonda "OneDrive'a yükle" hepsini sırayla gönderir.
  Tarama ML Kit Document Scanner (`play-services-mlkit-document-scanner`, galeriye kaydetmez); taramadan sonra her sayfa tek
  dokunuşla döndürülür (Google'ın ekranına tuş eklenemiyor). Sayfalar 200 dpi (A4'e göre) JPEG yapılıp "tarama" işi olarak gider.
  Son taramanın sayfaları (küçük resim, döndürme, arka planda hazırlık) ve tarayıcıyı açma `tarama/TaranmisSayfalar.kt`'te
  ortak; tarayıcının önbelleğe bıraktığı asıl resimler iş bitince silinir. **Tara ve yazdır** (`TaraYazdir`, ana ekrandan):
  kaydetmeden, sayfalar 300 dpi JPEG yapılıp `BelgeYukleyici.resimlerden` ile normal yazdırma yolundan (`AnaModel.taramayiYazdir`,
  doğrudan ya da bilgisayar üzerinden `is` işi) gider; bilgisayarda değişiklik gerekmez.
  Bilgisayar tarafı: `bilgisayar/src/Arsiv.cs` (`DiskArsiv`: kök\müşteri\grup\ad.pdf, klasörler harf farkı gözetmeden
  eşleşir, aynı ad → " 1"; `Pdf`: JPEG'lerden A4 sayfalı PDF). Kök varsayılanı `%OneDrive%\Modalt Uretim`.
  OneDrive sabahları kendiliğinden açılmayabiliyor (kapalıyken kaydedilen dosya yüklenmez): kök OneDrive klasöründeyse
  `bilgisayar/src/OneDrive.cs` OneDrive'ı `/background` ile başlatır (program açıldıktan 1 dk sonra, klasör listesi istenince
  ve kaydederken). OneDrive'ın ayarlarına dokunmaz (kullanıcı şirket bulutuna başka şey yedeklenmesin istiyor).
- `guncelleme/`: `guncelleme.json` denetimi, indirme + SHA-256 doğrulama, PackageInstaller ile kurulum.
- `ui/`: Compose ekranları. Durum `AnaModel`'de. Yazdırma sonucu penceresinde (`YazdirmaPenceresi`) eksik sayfalar
  `SayfaSecimi` ile küçük görselleri (`SayfaDurumu.onizleme`) ve numaralarıyla seçilir; önizlemesi olmayan sayfalar
  (Tara ve yazdır) `AnaModel.onizlemeleriHazirla` ile o an üretilir.

## Derleme

1. Android SDK: `araclar/sdk-kur.sh ~/android-sdk` ve `export ANDROID_HOME=~/android-sdk`.
2. Testler: `./gradlew testDebugUnitTest` (Maven 429 verirse `--max-workers=1` ile tekrar dene).

## Bilgisayar yolu (protokol)

- QR: `CIKTI1:<32 bayt gizli, base64url>`. Türetmeler HMAC-SHA256(gizli, ...): `cikti-konu` → konu `ck-` + base32[0:26]
  (cevaplar `konu-y`), `cikti-sifre` → AES-256-CBC anahtarı, `cikti-dogrulama` → HMAC anahtarı.
- Zarf: `01 | IV16 | AES-CBC-PKCS7 | HMAC-SHA256(önceki her şey)`. Paket: 4 bayt BE başlık uzunluğu + JSON başlık + her parça (4 bayt uzunluk + veri).
- Telefon → `konu`: `yokla`, `klasorler`, `iptal` (base64 metin), `parca` (ek, `is.ck`). İş paketi (`tur: is` = A4'e
  oturtulmuş sayfalar, ya da `tur: tarama` = taranmış sayfalar + musteri/grup/ad/kopya/renkli/yazdir/yon/kenar) 2.000.000
  baytlık dilimlere bölünür, her dilim ayrı zarf. Bilgisayar → `konu-y`: `cevap` (`hazir`/`yazdirildi`/`hata`/`eski`;
  taramada `tamam` + kayit/kayitHata/yazdirildi/yazdirmaHata; `klasorler` + gzip'li "müşteri TAB grup…" satırları,
  2.0'dan beri 2. parça gzip'li "müşteri TAB grup TAB pdfSayısı TAB yyyy-MM-dd" satırları).
  Cevap 3800 karakteri aşarsa ek (`cevap.ck`, ham zarf) olarak gider; telefon ekleri indirip açar.
- İş takibi (2.0): `is` başlığında `izle: true` varsa bilgisayar işi kuyruktan çıkana kadar izler: 4 sn'de bitmezse
  `basiliyor`, sorun değişince `sorun` (sorun = kagit-bitti/kagit-sikisti/kapak/kapali/hata/ilerlemiyor, basilan, toplam)
  ya da `devam`; sonunda `yazdirildi` (sorun, sorunVardi, izlenemedi) ya da `yarim` (basilan, toplam, sorun). `izle`
  yoksa (eski telefon) kuyruğa verince hemen `yazdirildi`. Telefon ilk cevabı 75 sn, her ara durumdan sonra 10 dk bekler
  (`BilgisayarYolu`, `BilgisayarKanali.cevaplariBekle`); süre biterse `Basarili(bilinmiyor)`. Taramalarda ve bilgisayardan
  yeniden yazdırmada telefona ara durum gitmez. Ara durumlar ntfy'nin günlük mesaj sınırından yer: gereksiz cevap ekleme.
- ntfy.sh ücretsiz sınırları (IP başına): günde 250 mesaj, ek başına 2 MiB, 3 saatte toplam 20 MiB ek, istek kovası 60 (5 sn'de 1).
  Telefon cevabı akışla bekler (yoklama döngüsü yok); `since` sunucunun yayın zamanından alınır. Bilgisayar iş yaşını
  sunucu saatine göre hesaplar (`open`/`keepalive` olayları), 180 sn'den eski işi basmaz, iptal için 1,5 sn bekler.
- Denemeler: `KopruTest` (C# vektörleriyle uyum), `bilgisayar/test` (`Deneme vektor|dogrula|alici`). Uçtan uca:
  `dotnet bilgisayar/test/bin/Debug/net8.0/Deneme.dll alici GIZLI 300 /tmp/cikti [sunucu]` çalışırken
  `CIKTI_NTFY=https://ntfy.sh CIKTI_GIZLI=GIZLI ./gradlew cleanTestDebugUnitTest testDebugUnitTest --tests '*KopruCanliTest'`.
- .NET 8 SDK: `/home/claude/dotnet` (yoksa Microsoft'un dotnet-install.sh betiğiyle kur). `bilgisayar/yayinla.sh`
  exe'yi derleyip `bilgisayar/Cikti.exe` (+ `CiktiAlici.exe` kopyası) ve `surum.txt`'yi yazar; program bundan kendini
  günceller. Onu `./yayinla.sh` çağırır (aşağıya bak).

## Yayınlama (telefona güncelleme gönderme)

1. Gizli imza deposunu bu deponun yanına klonla: `TheBurzzz/cikti-anahtar` → `../cikti-anahtar`.
   Her sürüm bu anahtarla imzalanmalı; ASLA yeni anahtar üretme (telefondaki uygulama güncellenemez olur).
2. `app/build.gradle.kts`: `versionCode` +1, `versionName` yükselt.
3. `surum-notlari.txt`: bu sürümün notları (her satır bir madde, kısa).
4. `./yayinla.sh`: test + imzalı derleme, sertifika kontrolü, `apk/Cikti-vX.Y.apk` ve `guncelleme.json` güncellenir, commit + push.
   Bilgisayardaki Çıktı da aynı sürüm numarasıyla derlenip yayınlanır (`bilgisayar/src/Program.cs` Surum ve
   `Cikti.csproj` Version, `versionName`'den yazılır). İki uygulamanın sürüm numarası hep aynı olmalı (kullanıcı istedi):
   yalnız biri değişse de ikisi birlikte yayınlanır.

Uygulama açılışta `https://raw.githubusercontent.com/TheBurzzz/cikti/main/guncelleme.json`'a bakar ve `kod` büyükse güncelleme önerir.

# Çıktı

Üretim dosyalarını telefondan **Epson L3260**'a doğru yönde yazdıran Android uygulaması.

PDF'te dikey ve yatay sayfalar karışık olsa da her sayfa kâğıda tam oturur: yatay sayfalar (ör. ölçü tablosu) dikey kâğıda kendiliğinden döndürülür, küçülüp köşeye sıkışmaz. Telefonun yazdırma ekranı açılmaz; dosya yazıcıya doğrudan gider.

## Kurulum

1. Bu sayfadaki [`apk`](apk) klasöründen `Cikti-vX.Y.apk` dosyasını telefona indir ve aç.
   Telefon "bilinmeyen uygulama" uyarısı verirse bu kaynağa izin ver ve **Yükle**'ye bas.
2. Çıktı'yı aç, **Yazıcı**'ya dokun ve listeden Epson L3260'ı seç. Telefon ile yazıcı aynı Wi-Fi ağında olmalı.
3. İstersen **Deneme sayfası yazdır** ile yönleri kontrol et.

## Kullanım

1. Belgeyi açtığın uygulamada **Paylaş** → **Çıktı**. Her uygulamadan olur (OneDrive, WhatsApp, Dosyalarım...).
   OneDrive'da: **Paylaş** → **Dosya gönder** → açılan listeden **Çıktı**. OneDrive dosyayı önce telefona
   (geçici olarak, İndirilenler'e kaydetmeden) indirir, sonra liste açılır.
2. Sayfalar kâğıda nasıl çıkacaksa öyle görünür. Çıkmasını istemediğin sayfaya dokun.
3. Kopya sayısını ve renk/siyah-beyazı seç, **Yazdır**'a bas. Gönderilince uygulama kapanır ve OneDrive'a dönersin.

Uygulamadan da **PDF seç ve yazdır** ile dosya seçilebilir. Yazıcıya ulaşılamazsa telefonun kendi yazdırma ekranıyla (yine doğru yönde) yazdırmak da mümkün.

## Tara: OneDrive'a kaydet ve yazdır

1. Çıktı → **Tara**. **Müşteri**yi listeden seç (SORGENFRI, LYKKA, DEERBERG en üstte), **Grup**u yaz.
   O adda (ya da `SIRENA2`, `SIRENA 3` gibi numaralı) klasör zaten varsa Çıktı sorar: **Buna ekle** ya da
   **Yeni klasör: SIRENA 4**. Her klasörün kaç PDF'i olduğu ve son PDF'in tarihi görünür.
2. **Model tara**: Google'ın tarayıcısı açılır (kenar bulma, kırpma, birden çok sayfa). Görüntüler galeriye kaydedilmez.
3. Taranan sayfalar görünür; bir sayfaya dokununca 90° döner. **PDF adı**nı (model) yaz → **Listeye ekle**.
4. Gruptaki diğer modeller için 2–3'ü tekrarla; müşteri ve grup aynı kalır.
5. Hepsi bitince **OneDrive'a yükle ve yazdır**.

Bilgisayardaki Çıktı her PDF'i OneDrive klasöründe `Müşteri\Grup\Ad.pdf` olarak kaydeder (klasör yoksa açar, aynı adda dosya
varsa `Ad 1.pdf` yapar); OneDrive dosyayı kendisi yükler. OneDrive kapalıysa (ör. sabah Windows açılınca kendiliğinden
açılmadıysa) bilgisayardaki Çıktı onu arka planda açar; OneDrive'ın ayarlarına dokunmaz, klasör yedeklemesi gibi şeyler açılmaz. Aynı anda sayfaları A4'e sığdırıp yazdırır. Yüklenemeyenler telefonda
kalır, sonra tekrar yüklenir. Kayıt klasörü bilgisayardaki Çıktı penceresinde değiştirilebilir.

## Tara ve yazdır: kaydetmeden

Çıktı → **Tara ve yazdır**: Google'ın tarayıcısı hemen açılır. Taranan sayfalar görünür (dokununca 90° döner);
kopya ve rengi seçip **Yazdır**'a bas. Sayfalar hiçbir yere kaydedilmez, OneDrive'a gitmez; iş bitince telefondan da silinir.
PDF yazdırmayla aynı yoldan gider: telefon yazıcının Wi-Fi'ındaysa doğrudan, değilse bilgisayar üzerinden.

## Kâğıt biterse, sıkışırsa, iş yarım kalırsa

İş bilgisayar üzerinden gittiyse telefon kâğıda çıkana kadar bekler (pencereyi kapatabilirsin, iş sürer):

- Kâğıt biterse, sıkışırsa ya da kapak açıksa ne yapacağın yazar; düzelince yazdırma kaldığı yerden sürer.
- İş yarım kalırsa (ör. sıkışan iş silindi) kaç sayfanın basıldığı görünür. Sayfalar küçük görselleri ve numaralarıyla
  çıkar, eksik olanlar seçili gelir: **Seçilenleri yazdır**. Arada sorun olduysa ya da kâğıt eksik çıktıysa
  (**Eksik sayfa var**) sayfalara dokunup kendin seçersin.
- Bilgisayardaki Çıktı da saatin yanında uyarır. Penceredeki listede bir işe tıklayınca sayfalar küçük görselleriyle
  açılır; tıklayıp seçtiklerini yeniden yazdırır. Son 3 saatin işleri durur.

Yazıcının durumunu Windows'tan okur. Sürücü durum bildirmiyorsa iş uzun süre ilerlemeyince "Yazıcı ilerlemiyor" der.
Yazıcıya Wi-Fi'dan doğrudan giden işte bu takip yok; eksik çıkan sayfa için **Eksik sayfa var**.

## Wi-Fi olmadan: iş bilgisayarı üzerinden

Telefon yazıcının Wi-Fi ağında değilse (mobil veri, başka telefonun interneti) iş, yazıcının bağlı olduğu bilgisayardaki **Çıktı** programıyla yazdırılır. Telefon ile bilgisayar internet üzerinden, şifreli konuşur.

1. Bilgisayarda [`bilgisayar/Cikti.exe`](bilgisayar/Cikti.exe)'yi indir ve aç. Windows "bilgisayarınız korundu" derse **Ek bilgi → Yine de çalıştır**.
   Program kendini kurar, Windows açılınca kendiliğinden başlar ve saatin yanındaki simgelerde durur.
2. Programda yazıcı olarak Epson L3260'ın seçili olduğuna bak.
3. Telefonda Çıktı → **Yazıcı** → **Bilgisayarla eşleştir**'e dokun ve programdaki QR kodu okut.

Bundan sonra **Yazdır**'a basınca telefon yazıcının Wi-Fi'ındaysa doğrudan, değilse bilgisayar üzerinden yazdırır. Bilgisayar açık ve internete bağlı olmalı. Bilgisayardaki Çıktı yeni sürümünü bu depodan kendisi indirip kurar (o sırada iş yoksa).

## Güncelleme

Uygulama her açılışta bu depodaki `guncelleme.json`'a bakar. Yeni sürüm varsa üstte **Güncelle** çıkar; dokununca indirir, doğrular ve kurar. İlk güncellemede Android, Çıktı'ya "bilinmeyen uygulamaları yükleme" izni sorar.

## Ayarlar

- Varsayılan renk: siyah-beyaz ya da renkli
- Yatay sayfanın üst kenarı kâğıdın soluna mı sağına mı gelsin
- Kenar boşluğu: 3, 5 ya da 10 mm

## Teknik

- Yazıcıyla IPP üzerinden konuşur, sayfaları PWG Raster olarak gönderir (yazıcı PDF ya da JPEG kabul ediyorsa onlar da desteklenir). Yazıcı ağda Bonjour ile bulunur; adresi değişirse kendiliğinden yeniden bulunur.
- Bilgisayar yolu: sayfalar telefonda dikey A4'e oturtulup JPEG olarak, uçtan uca şifreli (AES-256 + HMAC; anahtar yalnız telefonda ve bilgisayarda, QR ile paylaşılır) [ntfy.sh](https://ntfy.sh) üzerinden gider. ntfy.sh'in ücretsiz sınırları: günde 250 mesaj, 3 saatte toplam 20 MB.
- Arka planda hiçbir şey çalışmaz; uygulama sadece açıkken iş yapar.
- Kaynak kodu bu depoda. Uygulamanın imza anahtarı ayrı, gizli bir depoda tutulur.

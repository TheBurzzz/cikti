# Çıktı

Üretim dosyalarını telefondan **Epson L3260**'a doğru yönde yazdıran Android uygulaması.

PDF'te dikey ve yatay sayfalar karışık olsa da her sayfa kâğıda tam oturur: yatay sayfalar (ör. ölçü tablosu) dikey kâğıda kendiliğinden döndürülür, küçülüp köşeye sıkışmaz. Telefonun yazdırma ekranı açılmaz; dosya yazıcıya doğrudan gider.

## Kurulum

1. Bu sayfadaki [`apk`](apk) klasöründen `Cikti-vX.Y.apk` dosyasını telefona indir ve aç.
   Telefon "bilinmeyen uygulama" uyarısı verirse bu kaynağa izin ver ve **Yükle**'ye bas.
2. Çıktı'yı aç, **Yazıcı**'ya dokun ve listeden Epson L3260'ı seç. Telefon ile yazıcı aynı Wi-Fi ağında olmalı.
3. İstersen **Deneme sayfası yazdır** ile yönleri kontrol et.

## Kullanım

1. OneDrive'da PDF'i aç (ya da dosyayı seç) → **Paylaş** → **Çıktı**.
   Paylaş menüsünde yoksa **⋮ → Birlikte aç → Çıktı** da olur.
2. Sayfalar kâğıda nasıl çıkacaksa öyle görünür. Çıkmasını istemediğin sayfaya dokun.
3. Kopya sayısını ve renk/siyah-beyazı seç, **Yazdır**'a bas. Gönderilince uygulama kapanır ve OneDrive'a dönersin.

Uygulamadan da **PDF seç ve yazdır** ile dosya seçilebilir. Yazıcıya ulaşılamazsa telefonun kendi yazdırma ekranıyla (yine doğru yönde) yazdırmak da mümkün.

## Güncelleme

Uygulama her açılışta bu depodaki `guncelleme.json`'a bakar. Yeni sürüm varsa üstte **Güncelle** çıkar; dokununca indirir, doğrular ve kurar. İlk güncellemede Android, Çıktı'ya "bilinmeyen uygulamaları yükleme" izni sorar.

## Ayarlar

- Varsayılan renk: siyah-beyaz ya da renkli
- Yatay sayfanın üst kenarı kâğıdın soluna mı sağına mı gelsin
- Kenar boşluğu: 3, 5 ya da 10 mm

## Teknik

- Yazıcıyla IPP üzerinden konuşur, sayfaları PWG Raster olarak gönderir (yazıcı PDF ya da JPEG kabul ediyorsa onlar da desteklenir). Yazıcı ağda Bonjour ile bulunur; adresi değişirse kendiliğinden yeniden bulunur.
- Arka planda hiçbir şey çalışmaz; uygulama sadece açıkken iş yapar.
- Kaynak kodu bu depoda. Uygulamanın imza anahtarı ayrı, gizli bir depoda tutulur.

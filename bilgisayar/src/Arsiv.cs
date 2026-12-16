using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO;
using System.Text;

namespace Cikti
{
    /// <summary>Taramaların kaydedildiği yer: kök\müşteri\grup\ad.pdf (kök OneDrive'daki üretim klasörü).</summary>
    internal interface IArsiv
    {
        /// <summary>Kök klasör; yoksa ya da bulunamıyorsa null.</summary>
        string Kok { get; }

        /// <summary>Kökteki müşteri klasörleri ve her birinin içindeki klasörler (gruplar), sıralı.</summary>
        List<KeyValuePair<string, List<string>>> Klasorler();

        /// <summary>PDF'i kaydeder; "MÜŞTERİ › GRUP › AD.pdf" biçiminde göreli yolu döndürür.</summary>
        string Kaydet(string musteri, string grup, string ad, byte[] pdf);

        /// <summary>Her grup klasörünün içeriği: kaç PDF var, en son ne zaman eklendi (telefon aynı adlı klasörü sorarken gösterir).</summary>
        List<GrupAyrintisi> Ayrintilar();
    }

    internal sealed class GrupAyrintisi
    {
        public string Musteri = "";
        public string Grup = "";
        public int Pdf;
        /// <summary>En son değişen PDF'in tarihi; PDF yoksa klasörün tarihi.</summary>
        public DateTime? Son;
    }

    /// <summary>
    /// Diskteki klasöre (OneDrive'ın eşitlediği klasör) kaydeder; OneDrive dosyayı kendisi yükler (kapalıysa başlatılır).
    /// Var olan müşteri/grup klasörü büyük-küçük harf ve Türkçe harf farkı gözetmeden bulunur
    /// (ör. "CAROLINNE" yazılınca "CAROLİNNE" klasörü kullanılır). Aynı adda PDF varsa " 1", " 2"... eklenir.
    /// </summary>
    internal sealed class DiskArsiv : IArsiv
    {
        readonly Func<string> kok;

        public DiskArsiv(Func<string> kok) { this.kok = kok; }

        public string Kok
        {
            get
            {
                string k = kok();
                return !string.IsNullOrEmpty(k) && Directory.Exists(k) ? k : null;
            }
        }

        /// <summary>OneDrive'ın klasörü (Windows ortam değişkeninden); içinde "Modalt Uretim" varsa o.</summary>
        public static string VarsayilanKok()
        {
            foreach (string degisken in new[] { "OneDriveConsumer", "OneDrive" })
            {
                string od = Environment.GetEnvironmentVariable(degisken);
                if (string.IsNullOrEmpty(od) || !Directory.Exists(od)) continue;
                string uretim = Path.Combine(od, "Modalt Uretim");
                return Directory.Exists(uretim) ? uretim : od;
            }
            return null;
        }

        public List<KeyValuePair<string, List<string>>> Klasorler()
        {
            var sonuc = new List<KeyValuePair<string, List<string>>>();
            string k = Kok;
            if (k == null) return sonuc;
            OneDrive.GerekirseBaslat(k); // telefonda Tara açıldı: birazdan kaydedilecek
            foreach (string m in AltKlasorler(k))
                sonuc.Add(new KeyValuePair<string, List<string>>(m, AltKlasorler(Path.Combine(k, m))));
            return sonuc;
        }

        public List<GrupAyrintisi> Ayrintilar()
        {
            var sonuc = new List<GrupAyrintisi>();
            string k = Kok;
            if (k == null) return sonuc;
            foreach (string m in AltKlasorler(k))
            {
                foreach (string g in AltKlasorler(Path.Combine(k, m)))
                {
                    var a = new GrupAyrintisi { Musteri = m, Grup = g };
                    try
                    {
                        string yol = Path.Combine(k, m, g);
                        foreach (string f in Directory.GetFiles(yol, "*.pdf"))
                        {
                            a.Pdf++;
                            DateTime t = File.GetLastWriteTime(f);
                            if (a.Son == null || t > a.Son.Value) a.Son = t;
                        }
                        if (a.Son == null) a.Son = Directory.GetLastWriteTime(yol);
                    }
                    catch (Exception ex)
                    {
                        Kayit.Yaz("Klasör okunamadı: " + m + "\\" + g + ": " + ex.Message);
                    }
                    sonuc.Add(a);
                }
            }
            return sonuc;
        }

        static readonly StringComparer Siralama = StringComparer.Create(new CultureInfo("tr-TR"), true);

        static List<string> AltKlasorler(string yol)
        {
            var adlar = new List<string>();
            try
            {
                foreach (string d in Directory.GetDirectories(yol))
                {
                    var bilgi = new DirectoryInfo(d);
                    if ((bilgi.Attributes & (FileAttributes.Hidden | FileAttributes.System)) != 0) continue;
                    if (bilgi.Name.StartsWith(".") || bilgi.Name.StartsWith("~")) continue;
                    adlar.Add(bilgi.Name);
                }
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Klasörler okunamadı: " + yol + ": " + ex.Message);
            }
            adlar.Sort(Siralama);
            return adlar;
        }

        public string Kaydet(string musteri, string grup, string ad, byte[] pdf)
        {
            string k = Kok;
            if (k == null) throw new Exception("taramaların kaydedileceği klasör bulunamadı (bilgisayardaki Çıktı'da OneDrive klasörünü seç)");
            OneDrive.GerekirseBaslat(k); // kapalıysa dosya bilgisayarda kalır, yüklenmez
            string m = KlasorBul(k, Temizle(musteri, "müşteri"));
            string g = KlasorBul(Path.Combine(k, m), Temizle(grup, "grup"));
            string klasor = Path.Combine(k, m, g);
            Directory.CreateDirectory(klasor);

            string kok = Temizle(ad, "PDF adı");
            if (kok.EndsWith(".pdf", StringComparison.OrdinalIgnoreCase)) kok = kok.Substring(0, kok.Length - 4).TrimEnd();
            string dosya = Path.Combine(klasor, kok + ".pdf");
            for (int i = 1; File.Exists(dosya); i++) dosya = Path.Combine(klasor, kok + " " + i + ".pdf");

            // Önce OneDrive dışında yaz, sonra yerine taşı: OneDrive yarım dosya görmesin.
            string gecici = Path.Combine(Path.GetTempPath(), "cikti-" + Guid.NewGuid().ToString("N") + ".pdf");
            File.WriteAllBytes(gecici, pdf);
            try
            {
                File.Move(gecici, dosya);
            }
            finally
            {
                try { if (File.Exists(gecici)) File.Delete(gecici); } catch { }
            }
            return m + " › " + g + " › " + Path.GetFileName(dosya);
        }

        /// <summary>Klasörde aynı adı taşıyan (harf farkları gözetmeden) bir alt klasör varsa onun adını, yoksa verilen adı döndürür.</summary>
        static string KlasorBul(string ust, string ad)
        {
            if (!Directory.Exists(ust)) return ad;
            string aranan = Katla(ad);
            string benzer = null;
            foreach (string d in Directory.GetDirectories(ust))
            {
                string n = Path.GetFileName(d);
                if (string.Equals(n, ad, StringComparison.OrdinalIgnoreCase)) return n;
                if (benzer == null && Katla(n) == aranan) benzer = n;
            }
            return benzer ?? ad;
        }

        /// <summary>Karşılaştırma için: küçük harf, Türkçe harfler sadeleşir, boşluklar teke iner.</summary>
        public static string Katla(string s)
        {
            var sb = new StringBuilder();
            bool bosluk = false;
            foreach (char c0 in (s ?? "").Normalize(NormalizationForm.FormD))
            {
                if (CharUnicodeInfo.GetUnicodeCategory(c0) == UnicodeCategory.NonSpacingMark) continue;
                char c = char.ToLowerInvariant(c0);
                switch (c)
                {
                    case 'ı': c = 'i'; break;
                    case 'ş': c = 's'; break;
                    case 'ğ': c = 'g'; break;
                    case 'ü': c = 'u'; break;
                    case 'ö': c = 'o'; break;
                    case 'ç': c = 'c'; break;
                }
                if (char.IsWhiteSpace(c))
                {
                    bosluk = sb.Length > 0;
                    continue;
                }
                if (bosluk) sb.Append(' ');
                bosluk = false;
                sb.Append(c);
            }
            return sb.ToString();
        }

        static readonly string[] AyrilmisAdlar =
        {
            "CON", "PRN", "AUX", "NUL", "COM1", "COM2", "COM3", "COM4", "COM5", "COM6", "COM7", "COM8", "COM9",
            "LPT1", "LPT2", "LPT3", "LPT4", "LPT5", "LPT6", "LPT7", "LPT8", "LPT9",
        };

        /// <summary>Windows'ta dosya/klasör adı olamayacak karakterleri atar; boş kalırsa hata verir.</summary>
        public static string Temizle(string ad, string neyin)
        {
            var gecersiz = new HashSet<char>(Path.GetInvalidFileNameChars());
            var sb = new StringBuilder();
            foreach (char c in (ad ?? "").Trim())
                sb.Append(gecersiz.Contains(c) || char.IsControl(c) ? ' ' : c);
            string s = string.Join(" ", sb.ToString().Split(new[] { ' ' }, StringSplitOptions.RemoveEmptyEntries));
            s = s.TrimEnd('.', ' ');
            if (s.Length > 120) s = s.Substring(0, 120).TrimEnd('.', ' ');
            if (s.Length == 0 || s == "." || s == "..") throw new Exception(neyin + " boş");
            foreach (string r in AyrilmisAdlar)
                if (string.Equals(s, r, StringComparison.OrdinalIgnoreCase)) return s + "_";
            return s;
        }
    }

    /// <summary>
    /// JPEG sayfalardan PDF yapar: her sayfa A4 (resim yataysa yatay A4), resim sayfaya sığdırılıp ortalanır.
    /// Resimler yeniden sıkıştırılmadan gömülür.
    /// </summary>
    internal static class Pdf
    {
        const double A4Kisa = 595.28, A4Uzun = 841.89;

        public static byte[] Jpeglerden(IList<byte[]> jpegler)
        {
            if (jpegler == null || jpegler.Count == 0) throw new Exception("PDF için sayfa yok");
            var cikti = new MemoryStream();
            var konumlar = new List<long>();
            Action<string> yaz = delegate (string t)
            {
                byte[] b = Encoding.ASCII.GetBytes(t);
                cikti.Write(b, 0, b.Length);
            };
            Action<int> nesneBasi = delegate (int no)
            {
                while (konumlar.Count < no) konumlar.Add(0);
                konumlar[no - 1] = cikti.Position;
                yaz(no + " 0 obj\n");
            };
            yaz("%PDF-1.4\n");
            cikti.Write(new byte[] { (byte)'%', 0xE2, 0xE3, 0xCF, 0xD3, (byte)'\n' }, 0, 6);

            int n = jpegler.Count;
            // 1: katalog, 2: sayfalar, sonra her sayfa için 3 nesne: sayfa, resim, içerik.
            var cocuklar = new StringBuilder();
            for (int i = 0; i < n; i++) cocuklar.Append(3 + i * 3).Append(" 0 R ");

            nesneBasi(1);
            yaz("<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
            nesneBasi(2);
            yaz("<< /Type /Pages /Kids [" + cocuklar.ToString().TrimEnd() + "] /Count " + n + " >>\nendobj\n");

            for (int i = 0; i < n; i++)
            {
                byte[] j = jpegler[i];
                int gen, yuk, bilesen;
                JpegBilgisi(j, out gen, out yuk, out bilesen);
                bool yatay = gen > yuk;
                double sg = yatay ? A4Uzun : A4Kisa, sy = yatay ? A4Kisa : A4Uzun;
                double olcek = Math.Min(sg / gen, sy / yuk);
                double cg = gen * olcek, cy = yuk * olcek;
                int sayfaNo = 3 + i * 3, resimNo = sayfaNo + 1, icerikNo = sayfaNo + 2;

                nesneBasi(sayfaNo);
                yaz("<< /Type /Page /Parent 2 0 R /MediaBox [0 0 " + Sayi(sg) + " " + Sayi(sy) + "] /Resources << /XObject << /Im0 "
                    + resimNo + " 0 R >> >> /Contents " + icerikNo + " 0 R >>\nendobj\n");

                string renk = bilesen == 1 ? "/DeviceGray" : bilesen == 4 ? "/DeviceCMYK /Decode [1 0 1 0 1 0 1 0]" : "/DeviceRGB";
                nesneBasi(resimNo);
                yaz("<< /Type /XObject /Subtype /Image /Width " + gen + " /Height " + yuk + " /ColorSpace " + renk
                    + " /BitsPerComponent 8 /Filter /DCTDecode /Length " + j.Length + " >>\nstream\n");
                cikti.Write(j, 0, j.Length);
                yaz("\nendstream\nendobj\n");

                string icerik = "q " + Sayi(cg) + " 0 0 " + Sayi(cy) + " " + Sayi((sg - cg) / 2) + " " + Sayi((sy - cy) / 2) + " cm /Im0 Do Q\n";
                nesneBasi(icerikNo);
                yaz("<< /Length " + icerik.Length + " >>\nstream\n" + icerik + "endstream\nendobj\n");
            }

            long xref = cikti.Position;
            yaz("xref\n0 " + (konumlar.Count + 1) + "\n0000000000 65535 f \n");
            foreach (long k in konumlar) yaz(k.ToString("D10", CultureInfo.InvariantCulture) + " 00000 n \n");
            yaz("trailer\n<< /Size " + (konumlar.Count + 1) + " /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
            return cikti.ToArray();
        }

        static string Sayi(double d) { return d.ToString("0.##", CultureInfo.InvariantCulture); }

        /// <summary>JPEG'in SOF bölümünden genişlik, yükseklik ve renk bileşeni sayısı.</summary>
        public static void JpegBilgisi(byte[] j, out int genislik, out int yukseklik, out int bilesen)
        {
            if (j == null || j.Length < 4 || j[0] != 0xFF || j[1] != 0xD8) throw new Exception("sayfa JPEG değil");
            int i = 2;
            while (i + 4 <= j.Length)
            {
                if (j[i] != 0xFF) { i++; continue; }
                byte isaret = j[i + 1];
                if (isaret == 0xFF) { i++; continue; }
                if (isaret == 0xD8 || isaret == 0x01 || (isaret >= 0xD0 && isaret <= 0xD7)) { i += 2; continue; }
                int uzunluk = (j[i + 2] << 8) | j[i + 3];
                bool sof = isaret >= 0xC0 && isaret <= 0xCF && isaret != 0xC4 && isaret != 0xC8 && isaret != 0xCC;
                if (sof && i + 9 < j.Length)
                {
                    yukseklik = (j[i + 5] << 8) | j[i + 6];
                    genislik = (j[i + 7] << 8) | j[i + 8];
                    bilesen = j[i + 9];
                    if (genislik <= 0 || yukseklik <= 0) break;
                    return;
                }
                i += 2 + uzunluk;
            }
            throw new Exception("JPEG boyutu okunamadı");
        }
    }
}

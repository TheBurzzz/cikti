using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using System.Threading;
using Cikti.Kopru;

namespace Cikti
{
    /// <summary>
    /// Kullanım:
    ///   dotnet run -- vektor dosya.json        → C# tarafının deneme vektörlerini yazar
    ///   dotnet run -- dogrula dosya.json       → Kotlin tarafının yazdığı vektörleri doğrular
    ///   dotnet run -- alici GIZLI saniye klasor [sunucu] → ntfy üzerinden gerçek alıcıyı sahte yazıcıyla çalıştırır
    /// </summary>
    internal static class Deneme
    {
        static int Main(string[] a)
        {
            switch (a.Length > 0 ? a[0] : "")
            {
                case "vektor": Vektor(a[1]); return 0;
                case "dogrula": return Dogrula(a[1]);
                case "alici": return CanliAlici(a[1], int.Parse(a[2]), a[3], a.Length > 4 ? a[4] : null);
                default: Console.WriteLine("vektor | dogrula | alici"); return 2;
            }
        }

        static byte[] SabitGizli()
        {
            var g = new byte[32];
            for (int i = 0; i < 32; i++) g[i] = (byte)i;
            return g;
        }

        static string Hex(byte[] b)
        {
            var sb = new StringBuilder();
            foreach (byte x in b) sb.Append(x.ToString("x2"));
            return sb.ToString();
        }

        static byte[] HexCoz(string h)
        {
            var b = new byte[h.Length / 2];
            for (int i = 0; i < b.Length; i++) b[i] = Convert.ToByte(h.Substring(i * 2, 2), 16);
            return b;
        }

        static Paket OrnekPaket()
        {
            var baslik = new Dictionary<string, object>
            {
                { "tur", "is" }, { "no", "deneme-1" }, { "ad", "Üretim ŞĞÇ.pdf" }, { "kopya", 2 }, { "renkli", false }, { "sayfa", 2 },
            };
            return new Paket(baslik, new List<byte[]> { new byte[] { 0xFF, 0xD8, 1, 2, 3 }, new byte[] { 0xFF, 0xD8, 9 } });
        }

        static void Vektor(string dosya)
        {
            var a = new Anahtarlar(SabitGizli());
            byte[] paket = OrnekPaket().Yaz();
            var iv = new byte[16];
            for (int i = 0; i < 16; i++) iv[i] = (byte)(100 + i);
            byte[] zarf = Zarf.Kapat(a, paket, iv);
            var d = new Dictionary<string, object>
            {
                { "qr", a.QrMetni() },
                { "konu", a.Konu },
                { "sifre", Hex(a.Sifre) },
                { "dogrulama", Hex(a.Dogrulama) },
                { "paket", Hex(paket) },
                { "zarf", Hex(zarf) },
            };
            File.WriteAllText(dosya, Json.Yaz(d));
            Console.WriteLine("C# vektörleri yazıldı: " + a.Konu);
        }

        static int Dogrula(string dosya)
        {
            var d = Json.Nesne(File.ReadAllText(dosya));
            Anahtarlar a = Anahtarlar.QrdanOku(Json.Metin(d, "qr"));
            int hata = 0;
            Action<bool, string> kontrol = delegate (bool ok, string ad) { Console.WriteLine((ok ? "TAMAM " : "HATA  ") + ad); if (!ok) hata++; };
            kontrol(a != null, "qr okundu");
            if (a == null) return 1;
            kontrol(a.Konu == Json.Metin(d, "konu"), "konu aynı: " + a.Konu);
            kontrol(Hex(a.Sifre) == Json.Metin(d, "sifre"), "şifre anahtarı aynı");
            kontrol(Hex(a.Dogrulama) == Json.Metin(d, "dogrulama"), "doğrulama anahtarı aynı");
            byte[] acik = Zarf.Ac(a, HexCoz(Json.Metin(d, "zarf")));
            kontrol(Hex(acik) == Json.Metin(d, "paket"), "Kotlin zarfı C# ile açıldı");
            Paket p = Paket.Oku(acik);
            kontrol(Json.Metin(p.Baslik, "ad") == "Üretim ŞĞÇ.pdf", "başlık: " + Json.Metin(p.Baslik, "ad"));
            kontrol(p.Parcalar.Count == 2 && p.Parcalar[1].Length == 3, "parçalar");
            byte[] bozuk = HexCoz(Json.Metin(d, "zarf"));
            bozuk[20] ^= 1;
            bool reddedildi = false;
            try { Zarf.Ac(a, bozuk); } catch (ZarfHatasi) { reddedildi = true; }
            kontrol(reddedildi, "bozulmuş zarf reddedildi");
            string od = Path.Combine(Path.GetTempPath(), "OneDrive");
            kontrol(OneDrive.Icinde(Path.Combine(od, "Modalt Uretim"), new[] { od }), "OneDrive klasörünün içi");
            kontrol(OneDrive.Icinde(od, new[] { od + Path.DirectorySeparatorChar }), "OneDrive klasörünün kendisi");
            kontrol(!OneDrive.Icinde(od + " Yedek", new[] { od }), "benzer adlı klasör OneDrive sayılmaz");
            kontrol(!OneDrive.Icinde(Path.Combine(od, "x"), new string[0]), "OneDrive yoksa başlatılmaz");

            // İş takibi: kâğıt biter, devam eder, biter. Değişiklik art arda iki okumada görülünce sayılır.
            DateTime t0 = new DateTime(2026, 1, 1);
            var tk = new IsTakibi(4, t0);
            kontrol(!tk.Isle(new IsDurumu { Var = true }, t0.AddSeconds(1)), "takip: sorun yok, olay yok");
            kontrol(!tk.Isle(new IsDurumu { Var = true, Sorun = Sorun.KagitBitti, Basilan = 1 }, t0.AddSeconds(3)), "takip: tek okuma sayılmaz");
            kontrol(tk.Isle(new IsDurumu { Var = true, Sorun = Sorun.KagitBitti, Basilan = 1 }, t0.AddSeconds(4.5)) && tk.SuAnkiSorun == Sorun.KagitBitti, "takip: kâğıt bitti");
            kontrol(!tk.Isle(new IsDurumu { Var = true, Sorun = Sorun.KagitBitti, Basilan = 1 }, t0.AddSeconds(200)), "takip: sorun sürerken 'ilerlemiyor' denmez");
            kontrol(!tk.Isle(new IsDurumu { Var = true, Basilan = 2 }, t0.AddSeconds(210)), "takip: düzelme de iki okumayla");
            kontrol(tk.Isle(new IsDurumu { Var = true, Basilan = 2 }, t0.AddSeconds(211.5)) && tk.SuAnkiSorun == Sorun.Yok, "takip: devam");
            kontrol(tk.Isle(new IsDurumu { Var = false }, t0.AddSeconds(220)) && tk.Bitti && !tk.Yarim && tk.Basilan == 4, "takip: bitti, tamam");
            kontrol(tk.OlanSorun == Sorun.KagitBitti, "takip: arada kâğıt bitti");
            // Sıkışıp iptal edilen iş.
            var ty = new IsTakibi(5, t0);
            ty.Isle(new IsDurumu { Var = true, Sorun = Sorun.KagitSikisti, Basilan = 2 }, t0.AddSeconds(5));
            ty.Isle(new IsDurumu { Var = true, Sorun = Sorun.KagitSikisti, Basilan = 2 }, t0.AddSeconds(6.5));
            kontrol(!ty.Isle(new IsDurumu { Var = true, Siliniyor = true, Basilan = 2 }, t0.AddSeconds(8)) && ty.SuAnkiSorun == Sorun.KagitSikisti,
                "takip: iptal edilirken 'devam' denmez");
            kontrol(ty.Isle(new IsDurumu { Var = false }, t0.AddSeconds(10)) && ty.Bitti && ty.Yarim && ty.Basilan == 2, "takip: iptal edilen iş yarım, 2/5");
            kontrol(ty.OlanSorun == Sorun.KagitSikisti, "takip: arada sıkıştı");
            // Sıkışma bir kez görülüp iş hemen silindiyse de yarım kalan işin sorunu odur.
            var tz = new IsTakibi(3, t0);
            tz.Isle(new IsDurumu { Var = true, Sorun = Sorun.KagitSikisti, Basilan = 1 }, t0.AddSeconds(2));
            tz.Isle(new IsDurumu { Var = true, Siliniyor = true, Basilan = 1 }, t0.AddSeconds(3.5));
            tz.Isle(new IsDurumu { Var = false }, t0.AddSeconds(5));
            kontrol(tz.Yarim && tz.Basilan == 1 && tz.OlanSorun == Sorun.KagitSikisti, "takip: tek görülen sıkışma yarım işte sayılır");
            // Yazıcı bir an "kapalı" görünür (uyanırken): uyarı yok; uzun sürerse uyarı var ama sayfa kaybı sayılmaz.
            var tc = new IsTakibi(2, t0);
            kontrol(!tc.Isle(new IsDurumu { Var = true, Sorun = Sorun.Kapali }, t0.AddSeconds(1)), "takip: anlık 'kapalı' uyarı vermez");
            kontrol(!tc.Isle(new IsDurumu { Var = true }, t0.AddSeconds(2.5)) && tc.SuAnkiSorun == Sorun.Yok, "takip: 'kapalı' geçti");
            tc.Isle(new IsDurumu { Var = true, Sorun = Sorun.Kapali }, t0.AddSeconds(4));
            kontrol(tc.Isle(new IsDurumu { Var = true, Sorun = Sorun.Kapali }, t0.AddSeconds(5.5)) && tc.SuAnkiSorun == Sorun.Kapali, "takip: süren 'kapalı' uyarı verir");
            tc.Isle(new IsDurumu { Var = false }, t0.AddSeconds(30));
            kontrol(tc.Bitti && !tc.Yarim && tc.OlanSorun == Sorun.Yok, "takip: 'kapalı' sayfa kaybı sayılmaz");
            // Hiç kıpırdamayan iş: süre dolunca "ilerlemiyor", ama bitince sorun sayılmaz.
            var ti = new IsTakibi(2, t0);
            kontrol(!ti.Isle(new IsDurumu { Var = true }, t0.AddSeconds(100)), "takip: 100 sn normal");
            ti.Isle(new IsDurumu { Var = true }, t0.AddSeconds(130));
            kontrol(ti.Isle(new IsDurumu { Var = true }, t0.AddSeconds(131.5)) && ti.SuAnkiSorun == Sorun.Ilerlemiyor, "takip: 130 sn ilerlemiyor");
            ti.Isle(new IsDurumu { Var = false }, t0.AddSeconds(140));
            kontrol(ti.Bitti && !ti.Yarim && ti.OlanSorun == Sorun.Yok, "takip: ilerlemiyor tek başına sorun sayılmaz");
            // Hemen biten iş (kuyrukta hiç görülmedi).
            var th = new IsTakibi(3, t0);
            kontrol(th.Isle(new IsDurumu { Var = false }, t0.AddSeconds(1)) && th.Bitti && !th.Yarim, "takip: kuyrukta görülmeyen iş basılmış sayılır");

            // Sayfa aralıkları.
            kontrol(string.Join(",", SayfaAraligi.Coz("2-4, 6", 6)) == "2,3,4,6", "aralık: 2-4, 6");
            kontrol(string.Join(",", SayfaAraligi.Coz("5,1,1", 5)) == "1,5", "aralık: sıralı, tekrarsız");
            kontrol(SayfaAraligi.Coz("0-2", 5) == null && SayfaAraligi.Coz("3-9", 5) == null && SayfaAraligi.Coz("a", 5) == null && SayfaAraligi.Coz(" ", 5) == null, "aralık: yanlışlar reddedilir");
            kontrol(SayfaAraligi.Kalan(2, 5) == "3-5" && SayfaAraligi.Kalan(4, 5) == "5" && SayfaAraligi.Kalan(0, 5) == "1-5" && SayfaAraligi.Kalan(7, 5) == "3-5", "aralık: kalan sayfalar");
            return hata == 0 ? 0 : 1;
        }

        sealed class SahteYazici : IYazici
        {
            readonly string klasor;
            public int Sayac;
            public SahteYazici(string k) { klasor = k; }
            public string Ad { get { return "Sahte Yazıcı"; } }
            public bool Var { get { return true; } }
            public IIsIzleyici Yazdir(string isAdi, IList<byte[]> sayfalar, int kopya, bool renkli, Sigdirma sigdir)
            {
                Directory.CreateDirectory(klasor);
                for (int i = 0; i < sayfalar.Count; i++)
                    File.WriteAllBytes(Path.Combine(klasor, "is" + Sayac + "-sayfa" + (i + 1) + ".jpg"), sayfalar[i]);
                Sayac++;
                Console.WriteLine("YAZDIRILDI: " + isAdi + " · " + sayfalar.Count + " sayfa × " + kopya + " · renkli=" + renkli
                    + (sigdir != null ? " · sığdır " + (sigdir.Sola ? "sola" : "sağa") + " " + sigdir.KenarMm + " mm" : ""));
                // Adında KAGITBITER, YARIM, UZUN ya da KISA geçen işler izlenir (yazıcı sorunu canlandırılır).
                foreach (string tur in new[] { "KAGITBITER", "YARIM", "UZUN", "KISA" })
                    if (isAdi.Contains(tur)) return new SahteIzleyici(tur);
                return null;
            }
        }

        /// <summary>
        /// Kuyruktaki bir işi canlandırır (okumalar 1,5 sn arayla): KAGITBITER kâğıdı biter, sonra devam edip biter; YARIM sıkışıp
        /// iptal edilir (2/5); UZUN sorunsuz 7 sn sürer; KISA 1 sn'de biter.
        /// </summary>
        sealed class SahteIzleyici : IIsIzleyici
        {
            readonly string tur;
            readonly DateTime bas = DateTime.UtcNow;
            public SahteIzleyici(string tur) { this.tur = tur; }
            public IsDurumu Oku()
            {
                double t = (DateTime.UtcNow - bas).TotalSeconds;
                switch (tur)
                {
                    case "KAGITBITER":
                        if (t < 2) return new IsDurumu { Var = true };
                        if (t < 6) return new IsDurumu { Var = true, Sorun = Sorun.KagitBitti, Basilan = 1 };
                        if (t < 10) return new IsDurumu { Var = true, Basilan = 2 };
                        return new IsDurumu { Var = false };
                    case "YARIM":
                        if (t < 2) return new IsDurumu { Var = true, Basilan = 1 };
                        if (t < 6) return new IsDurumu { Var = true, Sorun = Sorun.KagitSikisti, Basilan = 2 };
                        if (t < 8) return new IsDurumu { Var = true, Siliniyor = true, Basilan = 2 };
                        return new IsDurumu { Var = false };
                    case "UZUN":
                        return new IsDurumu { Var = t < 7, Basilan = (int)(t / 3) };
                    default:
                        return new IsDurumu { Var = t < 1 };
                }
            }
        }

        static int CanliAlici(string gizliB64, int saniye, string klasor, string sunucu)
        {
            var a = new Anahtarlar(Taban64Url.Coz(gizliB64));
            string son = "";
            var yazici = new SahteYazici(klasor);
            // Taramalar klasor\arsiv altına kaydedilir (OneDrive yerine).
            string arsivKok = Path.Combine(klasor, "arsiv");
            Directory.CreateDirectory(Path.Combine(arsivKok, "LYKKA", "CIRCUS"));
            Directory.CreateDirectory(Path.Combine(arsivKok, "SORGENFRI", "ANNEMONE"));
            // Klasör listesi büyük olsun (cevap ek olarak gitsin).
            for (int i = 0; i < 300; i++) Directory.CreateDirectory(Path.Combine(arsivKok, "BUYUK MUSTERI", Guid.NewGuid().ToString("N")));
            var alici = new Alici(new Ntfy("Cikti-deneme", sunucu), delegate { return a; }, delegate { return yazici; },
                new DiskArsiv(delegate { return arsivKok; }),
                delegate { return son; }, delegate (string s) { son = s; }, "DENEME-PC", "1.6");
            alici.DurumDegisti += delegate { Console.WriteLine("DURUM: " + alici.DurumMetni); };
            alici.IsBitti += delegate (IsKaydi k) { Console.WriteLine("İŞ: " + k.Ad + " " + k.Durum); };
            alici.IsGuncellendi += delegate (IsKaydi k)
            {
                Console.WriteLine("İZLEME: " + k.Ad + " · " + (k.Yazdiriliyor ? (k.Sorun != Sorun.Yok ? Sorunlar.Baslik(k.Sorun) : "sürüyor")
                    : (k.Yarim ? "yarım " + k.Basilan + "/" + k.Sayfa : "bitti")));
            };
            alici.Baslat();
            Console.WriteLine("Konu: " + a.Konu);
            Thread.Sleep(saniye * 1000);
            alici.Durdur();
            return 0;
        }
    }
}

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
            return hata == 0 ? 0 : 1;
        }

        sealed class SahteYazici : IYazici
        {
            readonly string klasor;
            public int Sayac;
            public SahteYazici(string k) { klasor = k; }
            public string Ad { get { return "Sahte Yazıcı"; } }
            public bool Var { get { return true; } }
            public void Yazdir(string isAdi, IList<byte[]> sayfalar, int kopya, bool renkli, Sigdirma sigdir)
            {
                Directory.CreateDirectory(klasor);
                for (int i = 0; i < sayfalar.Count; i++)
                    File.WriteAllBytes(Path.Combine(klasor, "is" + Sayac + "-sayfa" + (i + 1) + ".jpg"), sayfalar[i]);
                Sayac++;
                Console.WriteLine("YAZDIRILDI: " + isAdi + " · " + sayfalar.Count + " sayfa × " + kopya + " · renkli=" + renkli
                    + (sigdir != null ? " · sığdır " + (sigdir.Sola ? "sola" : "sağa") + " " + sigdir.KenarMm + " mm" : ""));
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
            alici.Baslat();
            Console.WriteLine("Konu: " + a.Konu);
            Thread.Sleep(saniye * 1000);
            alici.Durdur();
            return 0;
        }
    }
}

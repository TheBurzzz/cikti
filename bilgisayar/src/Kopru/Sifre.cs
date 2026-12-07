using System;
using System.Collections.Generic;
using System.IO;
using System.Security.Cryptography;
using System.Text;

namespace CiktiAlici.Kopru
{
    /// <summary>
    /// Telefon ile bilgisayar arasındaki şifreli kanal (ntfy.sh üzerinden).
    /// Eşleştirmede paylaşılan 32 baytlık gizli anahtardan şunlar türetilir (HMAC-SHA256):
    /// konu adı ("cikti-konu"), AES-256 anahtarı ("cikti-sifre"), doğrulama anahtarı ("cikti-dogrulama").
    /// Telefon uygulamasındaki kopru/KopruSifre.kt ile birebir aynı olmalı.
    /// </summary>
    internal sealed class Anahtarlar
    {
        public const string QrOneki = "CIKTI1:";

        public readonly byte[] Gizli;
        public readonly byte[] Sifre;
        public readonly byte[] Dogrulama;
        public readonly string Konu;

        public Anahtarlar(byte[] gizli)
        {
            if (gizli == null || gizli.Length != 32) throw new ArgumentException("Gizli anahtar 32 bayt olmalı");
            Gizli = (byte[])gizli.Clone();
            Sifre = Hmac(Gizli, "cikti-sifre");
            Dogrulama = Hmac(Gizli, "cikti-dogrulama");
            Konu = "ck-" + Taban32.Kodla(Hmac(Gizli, "cikti-konu")).Substring(0, 26);
        }

        /// <summary>Bilgisayarın telefona cevap yazdığı konu.</summary>
        public string YanitKonusu { get { return Konu + "-y"; } }

        public string QrMetni() { return QrOneki + Taban64Url.Kodla(Gizli); }

        public static Anahtarlar Yeni()
        {
            var g = new byte[32];
            using (var r = RandomNumberGenerator.Create()) r.GetBytes(g);
            return new Anahtarlar(g);
        }

        public static Anahtarlar QrdanOku(string metin)
        {
            if (metin == null || !metin.StartsWith(QrOneki, StringComparison.Ordinal)) return null;
            try
            {
                byte[] g = Taban64Url.Coz(metin.Substring(QrOneki.Length).Trim());
                return g.Length == 32 ? new Anahtarlar(g) : null;
            }
            catch (FormatException) { return null; }
        }

        public static byte[] Hmac(byte[] anahtar, string metin)
        {
            using (var h = new HMACSHA256(anahtar)) return h.ComputeHash(Encoding.UTF8.GetBytes(metin));
        }
    }

    internal sealed class ZarfHatasi : Exception
    {
        public ZarfHatasi(string m) : base(m) { }
    }

    /// <summary>Şifreli zarf: [1] + IV(16) + AES-256-CBC(PKCS7) + HMAC-SHA256(önceki her şey).</summary>
    internal static class Zarf
    {
        public const byte Surum = 1;

        public static byte[] Kapat(Anahtarlar a, byte[] acik)
        {
            byte[] iv = new byte[16];
            using (var r = RandomNumberGenerator.Create()) r.GetBytes(iv);
            return Kapat(a, acik, iv);
        }

        public static byte[] Kapat(Anahtarlar a, byte[] acik, byte[] iv)
        {
            byte[] sifreli;
            using (Aes aes = Aes.Create())
            {
                aes.Mode = CipherMode.CBC;
                aes.Padding = PaddingMode.PKCS7;
                aes.Key = a.Sifre;
                aes.IV = iv;
                using (ICryptoTransform t = aes.CreateEncryptor()) sifreli = t.TransformFinalBlock(acik, 0, acik.Length);
            }
            var sonuc = new byte[1 + 16 + sifreli.Length + 32];
            sonuc[0] = Surum;
            Buffer.BlockCopy(iv, 0, sonuc, 1, 16);
            Buffer.BlockCopy(sifreli, 0, sonuc, 17, sifreli.Length);
            byte[] etiket;
            using (var h = new HMACSHA256(a.Dogrulama)) etiket = h.ComputeHash(sonuc, 0, 17 + sifreli.Length);
            Buffer.BlockCopy(etiket, 0, sonuc, 17 + sifreli.Length, 32);
            return sonuc;
        }

        public static byte[] Ac(Anahtarlar a, byte[] zarf)
        {
            if (zarf == null || zarf.Length < 1 + 16 + 16 + 32 || zarf[0] != Surum) throw new ZarfHatasi("tanınmayan zarf");
            int govde = zarf.Length - 32;
            byte[] beklenen;
            using (var h = new HMACSHA256(a.Dogrulama)) beklenen = h.ComputeHash(zarf, 0, govde);
            int fark = 0;
            for (int i = 0; i < 32; i++) fark |= beklenen[i] ^ zarf[govde + i];
            if (fark != 0) throw new ZarfHatasi("zarf doğrulanamadı (başka bir telefon ya da bozuk veri)");
            var iv = new byte[16];
            Buffer.BlockCopy(zarf, 1, iv, 0, 16);
            using (Aes aes = Aes.Create())
            {
                aes.Mode = CipherMode.CBC;
                aes.Padding = PaddingMode.PKCS7;
                aes.Key = a.Sifre;
                aes.IV = iv;
                using (ICryptoTransform t = aes.CreateDecryptor()) return t.TransformFinalBlock(zarf, 17, govde - 17);
            }
        }
    }

    /// <summary>Paket: 4 bayt (büyük-sonlu) başlık uzunluğu + başlık JSON (UTF-8) + her parça için 4 bayt uzunluk + veri.</summary>
    internal sealed class Paket
    {
        public readonly Dictionary<string, object> Baslik;
        public readonly List<byte[]> Parcalar;

        public Paket(Dictionary<string, object> baslik, List<byte[]> parcalar)
        {
            Baslik = baslik;
            Parcalar = parcalar ?? new List<byte[]>();
        }

        public byte[] Yaz()
        {
            using (var m = new MemoryStream())
            {
                byte[] b = Encoding.UTF8.GetBytes(Json.Yaz(Baslik));
                Uzunluk(m, b.Length);
                m.Write(b, 0, b.Length);
                foreach (byte[] p in Parcalar)
                {
                    Uzunluk(m, p.Length);
                    m.Write(p, 0, p.Length);
                }
                return m.ToArray();
            }
        }

        public static Paket Oku(byte[] v)
        {
            int i = 0;
            int bu = UzunlukOku(v, ref i);
            if (bu > v.Length - i) throw new ZarfHatasi("paket başlığı eksik");
            var baslik = Json.Nesne(Encoding.UTF8.GetString(v, i, bu));
            i += bu;
            var parcalar = new List<byte[]>();
            while (i < v.Length)
            {
                int pu = UzunlukOku(v, ref i);
                if (pu > v.Length - i) throw new ZarfHatasi("paket parçası eksik");
                var p = new byte[pu];
                Buffer.BlockCopy(v, i, p, 0, pu);
                parcalar.Add(p);
                i += pu;
            }
            return new Paket(baslik, parcalar);
        }

        static void Uzunluk(Stream m, int n)
        {
            m.WriteByte((byte)(n >> 24));
            m.WriteByte((byte)(n >> 16));
            m.WriteByte((byte)(n >> 8));
            m.WriteByte((byte)n);
        }

        static int UzunlukOku(byte[] v, ref int i)
        {
            if (i + 4 > v.Length) throw new ZarfHatasi("paket kısa");
            int n = (v[i] << 24) | (v[i + 1] << 16) | (v[i + 2] << 8) | v[i + 3];
            i += 4;
            if (n < 0) throw new ZarfHatasi("paket uzunluğu geçersiz");
            return n;
        }
    }

    internal static class Taban32
    {
        const string Alfabe = "abcdefghijklmnopqrstuvwxyz234567";

        public static string Kodla(byte[] veri)
        {
            var sb = new StringBuilder();
            int tampon = 0, bit = 0;
            foreach (byte b in veri)
            {
                tampon = (tampon << 8) | b;
                bit += 8;
                while (bit >= 5)
                {
                    sb.Append(Alfabe[(tampon >> (bit - 5)) & 31]);
                    bit -= 5;
                }
            }
            if (bit > 0) sb.Append(Alfabe[(tampon << (5 - bit)) & 31]);
            return sb.ToString();
        }
    }

    internal static class Taban64Url
    {
        public static string Kodla(byte[] v)
        {
            return Convert.ToBase64String(v).TrimEnd('=').Replace('+', '-').Replace('/', '_');
        }

        public static byte[] Coz(string s)
        {
            string t = s.Replace('-', '+').Replace('_', '/');
            switch (t.Length % 4)
            {
                case 2: t += "=="; break;
                case 3: t += "="; break;
            }
            return Convert.FromBase64String(t);
        }
    }
}

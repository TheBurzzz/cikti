using System;
using System.Collections.Generic;
using System.IO;
using System.Text;
using Cikti.Kopru;

namespace Cikti
{
    /// <summary>
    /// %APPDATA%\Cikti\ayarlar.txt (anahtar=değer). Eşleştirme anahtarı da burada durur.
    /// 1.0.0 ("Çıktı Alıcı") %APPDATA%\CiktiAlici kullanıyordu: oradaki ayarlar okunup yeni yere yazılır,
    /// böylece telefonun eşleştirmesi bozulmaz.
    /// </summary>
    internal sealed class Ayarlar
    {
        public static string Klasor
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Cikti"); }
        }

        public static string Dosya { get { return Path.Combine(Klasor, "ayarlar.txt"); } }

        public static string EskiKlasor
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "CiktiAlici"); }
        }

        static string EskiDosya { get { return Path.Combine(EskiKlasor, "ayarlar.txt"); } }

        readonly object kilit = new object();
        string gizli = "";
        string yazici = "";
        string sonMesaj = "";
        string arsiv = "";
        bool eslesti;
        DateTime sonKayit = DateTime.MinValue;

        public static Ayarlar Yukle()
        {
            var a = new Ayarlar();
            string kaynak = File.Exists(Dosya) ? Dosya : File.Exists(EskiDosya) ? EskiDosya : null;
            try
            {
                if (kaynak != null)
                {
                    foreach (string ham in File.ReadAllLines(kaynak, Encoding.UTF8))
                    {
                        int i = ham.IndexOf('=');
                        if (i <= 0) continue;
                        string k = ham.Substring(0, i).Trim(), v = ham.Substring(i + 1).Trim();
                        if (k == "gizli") a.gizli = v;
                        else if (k == "yazici") a.yazici = v;
                        else if (k == "sonMesaj") a.sonMesaj = v;
                        else if (k == "eslesti") a.eslesti = v == "1";
                        else if (k == "arsiv") a.arsiv = v;
                    }
                }
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Ayarlar okunamadı: " + ex.Message);
            }
            if (Anahtar(a.gizli) == null)
            {
                a.gizli = Taban64Url.Kodla(Anahtarlar.Yeni().Gizli);
                a.eslesti = false;
                a.sonMesaj = "";
                a.Kaydet();
            }
            else if (kaynak == EskiDosya)
            {
                a.Kaydet();
                Kayit.Yaz("Ayarlar eski klasörden taşındı.");
            }
            return a;
        }

        /// <summary>Ayarlar yeni yere taşındıysa eski klasörü (eski ayarlar, kayıt, güncelleme artıkları) siler.</summary>
        public static void EskiyiSil()
        {
            try
            {
                if (!Directory.Exists(EskiKlasor) || !File.Exists(Dosya)) return;
                string eski = Deger(EskiDosya, "gizli");
                // Taşınmamış bir eşleştirme varsa dokunma.
                if (!string.IsNullOrEmpty(eski) && eski != Deger(Dosya, "gizli")) return;
                Directory.Delete(EskiKlasor, true);
                Kayit.Yaz("Eski ayar klasörü silindi.");
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Eski ayar klasörü silinemedi: " + ex.Message);
            }
        }

        static string Deger(string dosya, string anahtar)
        {
            if (!File.Exists(dosya)) return null;
            foreach (string ham in File.ReadAllLines(dosya, Encoding.UTF8))
            {
                int i = ham.IndexOf('=');
                if (i > 0 && ham.Substring(0, i).Trim() == anahtar) return ham.Substring(i + 1).Trim();
            }
            return null;
        }

        static Anahtarlar Anahtar(string b64)
        {
            if (string.IsNullOrEmpty(b64)) return null;
            try
            {
                byte[] g = Taban64Url.Coz(b64);
                return g.Length == 32 ? new Anahtarlar(g) : null;
            }
            catch (FormatException) { return null; }
        }

        public Anahtarlar Anahtarlar
        {
            get { lock (kilit) return Anahtar(gizli); }
        }

        /// <summary>Yeni eşleştirme kodu üretir; eski telefon eşleşmesi geçersiz olur.</summary>
        public void YeniAnahtar()
        {
            lock (kilit)
            {
                gizli = Taban64Url.Kodla(Anahtarlar.Yeni().Gizli);
                eslesti = false;
                sonMesaj = "";
            }
            Kaydet();
        }

        public string Yazici
        {
            get { lock (kilit) return yazici; }
            set { lock (kilit) yazici = value ?? ""; Kaydet(); }
        }

        /// <summary>Taramaların kaydedildiği kök klasör (müşteri klasörlerinin olduğu yer). Boşsa OneDrive'dan tahmin edilir.</summary>
        public string Arsiv
        {
            get
            {
                lock (kilit)
                {
                    if (!string.IsNullOrEmpty(arsiv)) return arsiv;
                }
                return DiskArsiv.VarsayilanKok();
            }
            set { lock (kilit) arsiv = value ?? ""; Kaydet(); }
        }

        public bool Eslesti
        {
            get { lock (kilit) return eslesti; }
            set
            {
                lock (kilit)
                {
                    if (eslesti == value) return;
                    eslesti = value;
                }
                Kaydet();
            }
        }

        public string SonMesaj
        {
            get { lock (kilit) return sonMesaj; }
        }

        /// <summary>Son işlenen ntfy mesajı; diske en çok 5 saniyede bir yazılır.</summary>
        public void SonMesajYaz(string id)
        {
            bool yaz;
            lock (kilit)
            {
                sonMesaj = id ?? "";
                yaz = (DateTime.UtcNow - sonKayit).TotalSeconds >= 5;
            }
            if (yaz) Kaydet();
        }

        public void Kaydet()
        {
            try
            {
                string metin;
                lock (kilit)
                {
                    sonKayit = DateTime.UtcNow;
                    var sb = new StringBuilder();
                    sb.Append("gizli=").Append(gizli).Append("\r\n");
                    sb.Append("yazici=").Append(yazici).Append("\r\n");
                    sb.Append("sonMesaj=").Append(sonMesaj).Append("\r\n");
                    sb.Append("eslesti=").Append(eslesti ? "1" : "0").Append("\r\n");
                    sb.Append("arsiv=").Append(arsiv).Append("\r\n");
                    metin = sb.ToString();
                }
                Directory.CreateDirectory(Klasor);
                string gecici = Dosya + ".yeni";
                File.WriteAllText(gecici, metin, new UTF8Encoding(false));
                if (File.Exists(Dosya)) File.Delete(Dosya);
                File.Move(gecici, Dosya);
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Ayarlar kaydedilemedi: " + ex.Message);
            }
        }
    }
}

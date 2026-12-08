using System;
using System.Diagnostics;
using System.Globalization;
using System.IO;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace Cikti
{
    internal sealed class GuncellemeBilgisi
    {
        public string Surum = "";
        public long Boyut;
        public string Sha256 = "";
        public string Notlar = "";
    }

    /// <summary>Program içinden güncelleme: GitHub'daki bilgisayar/surum.txt'ye bakar, yeni exe'yi indirir,
    /// doğrular (boyut + SHA-256), kendini değiştirip yeniden açar.</summary>
    internal static class Guncelleme
    {
        const string Depo = "https://raw.githubusercontent.com/TheBurzzz/cikti/main/bilgisayar/";
        const string SurumAdresi = Depo + "surum.txt";
        const string ExeAdresi = Depo + "Cikti.exe";

        static string Klasor { get { return Path.Combine(Ayarlar.Klasor, "guncelleme"); } }

        sealed class ZamanliIstemci : WebClient
        {
            readonly int sure;
            public ZamanliIstemci(int ms) { sure = ms; }
            protected override WebRequest GetWebRequest(Uri adres)
            {
                WebRequest r = base.GetWebRequest(adres);
                r.Timeout = sure;
                var h = r as HttpWebRequest;
                if (h != null) { h.ReadWriteTimeout = sure; h.UserAgent = "Cikti/" + Program.Surum; }
                return r;
            }
        }

        static void Hazirla()
        {
            try { ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12; } catch { }
        }

        /// <summary>Daha yeni sürüm varsa bilgisini, yoksa (ya da internet yoksa) null döner.</summary>
        public static GuncellemeBilgisi Kontrol()
        {
            string hata;
            return Kontrol(out hata);
        }

        /// <summary>Daha yeni sürüm varsa bilgisini döner; güncelse null ve [hata] null; bakılamadıysa null ve [hata] dolu.</summary>
        public static GuncellemeBilgisi Kontrol(out string hata)
        {
            hata = null;
            try
            {
                Hazirla();
                string metin;
                using (var w = new ZamanliIstemci(10000))
                {
                    w.Encoding = Encoding.UTF8;
                    metin = w.DownloadString(SurumAdresi + "?t=" + DateTime.UtcNow.Ticks.ToString(CultureInfo.InvariantCulture));
                }
                var b = new GuncellemeBilgisi();
                foreach (string ham in metin.Split('\n'))
                {
                    string satir = ham.Trim().TrimStart('﻿');
                    int i = satir.IndexOf('=');
                    if (i <= 0) continue;
                    string k = satir.Substring(0, i).Trim(), v = satir.Substring(i + 1).Trim();
                    if (k == "surum") b.Surum = v;
                    else if (k == "boyut") long.TryParse(v, NumberStyles.Integer, CultureInfo.InvariantCulture, out b.Boyut);
                    else if (k == "sha256") b.Sha256 = v.ToLowerInvariant();
                    else if (k == "notlar") b.Notlar = v;
                }
                Version yeni, simdiki;
                if (!Version.TryParse(b.Surum, out yeni) || !Version.TryParse(Program.Surum, out simdiki)) return null;
                if (yeni <= simdiki || b.Sha256.Length != 64) return null;
                return b;
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Güncelleme kontrol edilemedi: " + ex.Message);
                hata = ex.Message;
                return null;
            }
        }

        /// <summary>
        /// Yeni exe'yi indirir, doğrular ve "/guncelle pid" ile başlatır; çağıran program kapanmalı.
        /// [sessiz]: kendiliğinden güncelleme; yeni sürüm pencere açmadan başlar.
        /// </summary>
        public static void IndirVeBaslat(GuncellemeBilgisi b, bool sessiz)
        {
            Hazirla();
            Directory.CreateDirectory(Klasor);
            string yol = Path.Combine(Klasor, "Cikti-" + b.Surum + ".exe");
            if (File.Exists(yol)) File.Delete(yol);
            using (var w = new ZamanliIstemci(60000))
                w.DownloadFile(ExeAdresi + "?t=" + DateTime.UtcNow.Ticks.ToString(CultureInfo.InvariantCulture), yol);
            long boyut = new FileInfo(yol).Length;
            if ((b.Boyut > 0 && boyut != b.Boyut) || Ozet(yol) != b.Sha256)
            {
                try { File.Delete(yol); } catch { }
                throw new Exception("İndirilen dosya doğrulanamadı (yarım inmiş olabilir). Birazdan tekrar dene.");
            }
            Yerel.IsaretiKaldir(yol);
            Kayit.Yaz("Güncelleme indirildi: " + b.Surum);
            Process.Start(new ProcessStartInfo(yol, "/guncelle " + Process.GetCurrentProcess().Id + (sessiz ? " sessiz" : "")) { UseShellExecute = false });
        }

        static string Ozet(string yol)
        {
            using (SHA256 s = SHA256.Create())
            using (FileStream f = File.OpenRead(yol))
            {
                var sb = new StringBuilder();
                foreach (byte x in s.ComputeHash(f)) sb.Append(x.ToString("x2", CultureInfo.InvariantCulture));
                return sb.ToString();
            }
        }

        /// <summary>
        /// Yeni sürüm: eski programın kapanmasını bekler, kendini yerine koyar ve programı yeniden açar.
        /// Eski adlı (1.0.0, "Çıktı Alıcı") kurulumdan geliniyorsa yeni yere taşınır.
        /// </summary>
        public static int Uygula(int eskiPid, bool sessiz)
        {
            try
            {
                if (eskiPid > 0)
                {
                    try { using (Process p = Process.GetProcessById(eskiPid)) p.WaitForExit(20000); }
                    catch { }
                }
                Directory.CreateDirectory(Kurulum.Klasor);
                Kurulum.YeriniAl(Path.GetFullPath(Application.ExecutablePath), Kurulum.HedefExe);
                Yerel.IsaretiKaldir(Kurulum.HedefExe);
                Kurulum.OtomatikBaslat();
                Kurulum.EskiyiTemizle();
                Kayit.Yaz("Güncellendi: " + Program.Surum);
                Process.Start(new ProcessStartInfo(Kurulum.HedefExe, "/guncellendi" + (sessiz ? " sessiz" : "")) { UseShellExecute = false, WorkingDirectory = Kurulum.Klasor });
                return 0;
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Güncelleme uygulanamadı: " + ex);
                if (!sessiz)
                    MessageBox.Show("Güncelleme tamamlanamadı:\n\n" + ex.Message, Program.Ad, MessageBoxButtons.OK, MessageBoxIcon.Warning);
                // Kurulu olan (yoksa eski adlı) programı yeniden aç: yazdırma durmasın.
                string calistir = File.Exists(Kurulum.HedefExe) ? Kurulum.HedefExe : File.Exists(Kurulum.EskiExe) ? Kurulum.EskiExe : null;
                if (calistir != null)
                {
                    try
                    {
                        Process.Start(new ProcessStartInfo(calistir, sessiz ? "/arkaplan" : "")
                        {
                            UseShellExecute = false,
                            WorkingDirectory = Path.GetDirectoryName(calistir),
                        });
                    }
                    catch { }
                }
                return 1;
            }
        }

        /// <summary>Açılıştan birkaç saniye sonra güncelleme artıklarını ve eski adlı kurulumdan kalanları siler.</summary>
        public static void SonraTemizle()
        {
            var t = new Thread(delegate ()
            {
                Thread.Sleep(5000);
                try
                {
                    if (Directory.Exists(Klasor))
                        foreach (string f in Directory.GetFiles(Klasor))
                            try { File.Delete(f); } catch { }
                    if (Directory.Exists(Kurulum.Klasor))
                        foreach (string f in Directory.GetFiles(Kurulum.Klasor, "*.eski"))
                            try { File.Delete(f); } catch { }
                }
                catch { }
                Kurulum.EskiyiTemizle();
                Ayarlar.EskiyiSil();
            });
            t.IsBackground = true;
            t.SetApartmentState(ApartmentState.STA); // kısayol (WScript.Shell) gerekebilir
            t.Name = "GuncellemeTemizle";
            t.Start();
        }
    }
}

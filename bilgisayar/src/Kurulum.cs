using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using System.Windows.Forms;
using Microsoft.Win32;

namespace Cikti
{
    /// <summary>
    /// Kullanıcıya özel kurulum (yönetici izni gerekmez): %LOCALAPPDATA%\Programs\Cikti\Cikti.exe,
    /// Başlat menüsü ve masaüstü kısayolu, Windows açılınca arka planda başlama.
    /// 1.0.0'ın adı "Çıktı Alıcı" idi (Programs\CiktiAlici, "Çıktı Alıcı" kısayolları, "CiktiAlici" başlatma kaydı):
    /// bunlar yenisine taşınır. Ayarlar (eşleştirme) <see cref="Ayarlar"/> içinde taşınır.
    /// </summary>
    internal static class Kurulum
    {
        const string CalistirAnahtari = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string DegerAdi = "Cikti";
        const string KisayolAdi = "Çıktı.lnk";
        const string EskiDegerAdi = "CiktiAlici";
        const string EskiKisayolAdi = "Çıktı Alıcı.lnk";

        static string Programlar
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs"); }
        }

        public static string Klasor { get { return Path.Combine(Programlar, "Cikti"); } }

        public static string HedefExe { get { return Path.Combine(Klasor, "Cikti.exe"); } }

        static string EskiKlasor { get { return Path.Combine(Programlar, "CiktiAlici"); } }

        public static string EskiExe { get { return Path.Combine(EskiKlasor, "CiktiAlici.exe"); } }

        static string[] KisayolKlasorleri
        {
            get
            {
                return new[]
                {
                    Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                    Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                };
            }
        }

        /// <summary>İndirilen exe'yi yerine koyar. Açık olan (eski adlı olan dahil) program varsa önce kapatır.</summary>
        public static void Kur(string kaynakExe)
        {
            Directory.CreateDirectory(Klasor);
            AcikOlaniKapat();
            YeriniAl(kaynakExe, HedefExe);
            Yerel.IsaretiKaldir(HedefExe);
            OtomatikBaslat();
            foreach (string k in KisayolKlasorleri)
            {
                try { Kisayol(Path.Combine(k, KisayolAdi)); }
                catch (Exception ex) { Kayit.Yaz("Kısayol oluşturulamadı: " + ex.Message); }
            }
            EskiyiTemizle();
            Kayit.Yaz("Kuruldu: " + Program.Surum + " → " + HedefExe);
        }

        static bool AcikMi()
        {
            try
            {
                using (Mutex.OpenExisting(Program.TekKopyaAdi)) return true;
            }
            catch { return false; }
        }

        static void AcikOlaniKapat()
        {
            if (!AcikMi()) return;
            Ipc.Gonder("cik");
            for (int i = 0; i < 50; i++)
            {
                Thread.Sleep(100);
                if (!AcikMi()) return;
            }
            // Komutu almadıysa zorla kapat (iki kopya aynı anda çalışırsa işler iki kez basılır).
            int ben = Process.GetCurrentProcess().Id;
            foreach (string ad in new[] { "Cikti", "CiktiAlici" })
            {
                foreach (Process p in Process.GetProcessesByName(ad))
                {
                    using (p)
                    {
                        if (p.Id == ben) continue;
                        try
                        {
                            p.Kill();
                            p.WaitForExit(3000);
                            Kayit.Yaz("Açık program kapatıldı: " + ad);
                        }
                        catch { }
                    }
                }
            }
        }

        /// <summary>Hedefi kaynakla değiştirir; hedef hâlâ kullanımdaysa adını değiştirip yenisini koyar.</summary>
        public static void YeriniAl(string kaynak, string hedef)
        {
            if (AyniYol(kaynak, hedef)) return;
            Exception son = null;
            for (int i = 0; i < 10; i++)
            {
                try
                {
                    File.Copy(kaynak, hedef, true);
                    return;
                }
                catch (Exception ex)
                {
                    son = ex;
                    Thread.Sleep(300);
                }
            }
            string eski = hedef + "." + DateTime.Now.Ticks + ".eski";
            File.Move(hedef, eski);
            try
            {
                File.Copy(kaynak, hedef, true);
            }
            catch (Exception ex)
            {
                try { File.Move(eski, hedef); } catch { }
                throw new Exception("Program dosyası değiştirilemedi: " + ex.Message + (son != null ? " / " + son.Message : ""));
            }
        }

        static bool AyniYol(string a, string b)
        {
            return string.Equals(Path.GetFullPath(a).TrimEnd('\\'), Path.GetFullPath(b).TrimEnd('\\'), StringComparison.OrdinalIgnoreCase);
        }

        public static void OtomatikBaslat()
        {
            try
            {
                using (RegistryKey k = Registry.CurrentUser.CreateSubKey(CalistirAnahtari))
                    k.SetValue(DegerAdi, "\"" + HedefExe + "\" /arkaplan");
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Otomatik başlatma ayarlanamadı: " + ex.Message);
            }
        }

        /// <summary>
        /// Eski adlı ("Çıktı Alıcı") kurulumdan kalanları kaldırır: başlatma kaydı, kısayollar (yerlerine yenisi konur)
        /// ve program klasörü. Her açılışta çağrılabilir; yapacak bir şey yoksa hiçbir şey yapmaz.
        /// </summary>
        public static void EskiyiTemizle()
        {
            try
            {
                using (RegistryKey k = Registry.CurrentUser.OpenSubKey(CalistirAnahtari, true))
                    if (k != null && k.GetValue(EskiDegerAdi) != null) k.DeleteValue(EskiDegerAdi, false);
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Eski başlatma kaydı silinemedi: " + ex.Message);
            }
            foreach (string k in KisayolKlasorleri)
            {
                string eski = Path.Combine(k, EskiKisayolAdi);
                try
                {
                    if (!File.Exists(eski)) continue;
                    File.Delete(eski);
                    Kisayol(Path.Combine(k, KisayolAdi));
                    Kayit.Yaz("Kısayol yenilendi: " + Path.Combine(k, KisayolAdi));
                }
                catch (Exception ex)
                {
                    Kayit.Yaz("Eski kısayol değiştirilemedi: " + ex.Message);
                }
            }
            try
            {
                if (Directory.Exists(EskiKlasor) && !AyniYol(EskiKlasor, Path.GetDirectoryName(Application.ExecutablePath)))
                {
                    Directory.Delete(EskiKlasor, true);
                    Kayit.Yaz("Eski program klasörü silindi.");
                }
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Eski program klasörü silinemedi: " + ex.Message);
            }
        }

        static void Kisayol(string yol)
        {
            Type tur = Type.GetTypeFromProgID("WScript.Shell");
            if (tur == null) return;
            object kabuk = Activator.CreateInstance(tur);
            object kisayol = null;
            try
            {
                kisayol = tur.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, kabuk, new object[] { yol });
                Type k = kisayol.GetType();
                k.InvokeMember("TargetPath", BindingFlags.SetProperty, null, kisayol, new object[] { HedefExe });
                k.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, kisayol, new object[] { Klasor });
                k.InvokeMember("IconLocation", BindingFlags.SetProperty, null, kisayol, new object[] { HedefExe + ",0" });
                k.InvokeMember("Description", BindingFlags.SetProperty, null, kisayol, new object[] { "Telefondan gelen işleri yazdırır" });
                k.InvokeMember("Save", BindingFlags.InvokeMethod, null, kisayol, null);
            }
            finally
            {
                if (kisayol != null) Marshal.FinalReleaseComObject(kisayol);
                Marshal.FinalReleaseComObject(kabuk);
            }
        }

        public static void Kaldir()
        {
            AcikOlaniKapat();
            try
            {
                using (RegistryKey k = Registry.CurrentUser.OpenSubKey(CalistirAnahtari, true))
                {
                    if (k != null)
                    {
                        k.DeleteValue(DegerAdi, false);
                        k.DeleteValue(EskiDegerAdi, false);
                    }
                }
            }
            catch { }
            foreach (string k in KisayolKlasorleri)
            {
                foreach (string ad in new[] { KisayolAdi, EskiKisayolAdi })
                {
                    string yol = Path.Combine(k, ad);
                    try { if (File.Exists(yol)) File.Delete(yol); } catch { }
                }
            }
            // Çalışan exe kendini silemez: kapandıktan sonra komut satırı silsin.
            try
            {
                Process.Start(new ProcessStartInfo("cmd.exe",
                    "/c ping 127.0.0.1 -n 3 > nul & rmdir /s /q \"" + Klasor + "\" & rmdir /s /q \"" + EskiKlasor + "\"")
                {
                    CreateNoWindow = true,
                    UseShellExecute = false,
                    WindowStyle = ProcessWindowStyle.Hidden,
                });
            }
            catch { }
        }
    }
}

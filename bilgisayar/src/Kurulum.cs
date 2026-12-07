using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Threading;
using Microsoft.Win32;

namespace CiktiAlici
{
    /// <summary>
    /// Kullanıcıya özel kurulum (yönetici izni gerekmez): %LOCALAPPDATA%\Programs\CiktiAlici\CiktiAlici.exe,
    /// Başlat menüsü ve masaüstü kısayolu, Windows açılınca arka planda başlama.
    /// </summary>
    internal static class Kurulum
    {
        const string CalistirAnahtari = @"Software\Microsoft\Windows\CurrentVersion\Run";
        const string DegerAdi = "CiktiAlici";
        const string KisayolAdi = "Çıktı Alıcı.lnk";

        public static string Klasor
        {
            get { return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "CiktiAlici"); }
        }

        public static string HedefExe { get { return Path.Combine(Klasor, "CiktiAlici.exe"); } }

        /// <summary>İndirilen exe'yi yerine koyar. Açık eski sürüm varsa önce kapatır.</summary>
        public static void Kur(string kaynakExe)
        {
            Directory.CreateDirectory(Klasor);
            AcikOlaniKapat();
            YeriniAl(kaynakExe, HedefExe);
            Yerel.IsaretiKaldir(HedefExe);
            OtomatikBaslat();
            try
            {
                Kisayol(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), KisayolAdi));
                Kisayol(Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), KisayolAdi));
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Kısayol oluşturulamadı: " + ex.Message);
            }
            Kayit.Yaz("Kuruldu: " + Program.Surum + " → " + HedefExe);
        }

        static void AcikOlaniKapat()
        {
            bool acik;
            try
            {
                using (Mutex m = Mutex.OpenExisting(Program.TekKopyaAdi)) acik = true;
            }
            catch { acik = false; }
            if (!acik) return;
            Ipc.Gonder("cik");
            for (int i = 0; i < 50; i++)
            {
                Thread.Sleep(100);
                try { using (Mutex m = Mutex.OpenExisting(Program.TekKopyaAdi)) { } }
                catch { return; }
            }
        }

        /// <summary>Hedefi kaynakla değiştirir; hedef hâlâ kullanımdaysa adını değiştirip yenisini koyar.</summary>
        public static void YeriniAl(string kaynak, string hedef)
        {
            if (string.Equals(Path.GetFullPath(kaynak), Path.GetFullPath(hedef), StringComparison.OrdinalIgnoreCase)) return;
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
                    if (k != null) k.DeleteValue(DegerAdi, false);
            }
            catch { }
            foreach (string yol in new[]
            {
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Programs), KisayolAdi),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory), KisayolAdi),
            })
            {
                try { if (File.Exists(yol)) File.Delete(yol); } catch { }
            }
            // Çalışan exe kendini silemez: kapandıktan sonra komut satırı silsin.
            try
            {
                Process.Start(new ProcessStartInfo("cmd.exe", "/c ping 127.0.0.1 -n 3 > nul & rmdir /s /q \"" + Klasor + "\"")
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

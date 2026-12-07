using System;
using System.Diagnostics;
using System.IO;
using System.Threading;
using System.Windows.Forms;

namespace CiktiAlici
{
    internal static class Program
    {
        public const string Surum = "1.0.0";
        public const string TekKopyaAdi = "Local\\CiktiAlici_Tek";

        [STAThread]
        static int Main(string[] args)
        {
            string komut = args.Length > 0 ? args[0].Trim().TrimStart('/', '-').ToLowerInvariant() : "";
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.SetUnhandledExceptionMode(UnhandledExceptionMode.CatchException);
            Application.ThreadException += delegate (object s, ThreadExceptionEventArgs e) { BeklenmedikHata(e.Exception); };
            AppDomain.CurrentDomain.UnhandledException += delegate (object s, UnhandledExceptionEventArgs e) { BeklenmedikHata(e.ExceptionObject as Exception); };

            try
            {
                if (komut == "guncelle")
                {
                    int pid;
                    int.TryParse(args.Length > 1 ? args[1] : "0", out pid);
                    return Guncelleme.Uygula(pid);
                }
                if (komut == "kaldir")
                {
                    Kurulum.Kaldir();
                    MessageBox.Show("Çıktı Alıcı kaldırıldı.", "Çıktı Alıcı", MessageBoxButtons.OK, MessageBoxIcon.Information);
                    return 0;
                }

                // İndirilen dosya çalıştırıldı: kendini yerine koy, kurulu olanı aç.
                string bu = Path.GetFullPath(Application.ExecutablePath);
                if (!string.Equals(bu, Path.GetFullPath(Kurulum.HedefExe), StringComparison.OrdinalIgnoreCase))
                {
                    Kurulum.Kur(bu);
                    Process.Start(new ProcessStartInfo(Kurulum.HedefExe, "/kuruldu") { UseShellExecute = false, WorkingDirectory = Kurulum.Klasor });
                    return 0;
                }

                bool ilk;
                using (var tek = new Mutex(true, TekKopyaAdi, out ilk))
                {
                    if (!ilk)
                    {
                        Ipc.Gonder("goster");
                        return 0;
                    }
                    Kurulum.OtomatikBaslat();
                    if (komut == "guncellendi") Guncelleme.SonraTemizle();
                    Application.Run(new Baglam(komut == "arkaplan"));
                }
                return 0;
            }
            catch (Exception ex)
            {
                BeklenmedikHata(ex);
                return 1;
            }
        }

        static int hataAcik;

        public static void BeklenmedikHata(Exception ex)
        {
            Kayit.Yaz("BEKLENMEDİK HATA: " + ex);
            if (Interlocked.Exchange(ref hataAcik, 1) == 1) return;
            try
            {
                MessageBox.Show("Beklenmedik bir hata oldu:\n\n" + (ex != null ? ex.Message : "?") + "\n\nAyrıntı: " + Kayit.Dosya, "Çıktı Alıcı", MessageBoxButtons.OK, MessageBoxIcon.Error);
            }
            catch { }
            finally
            {
                Interlocked.Exchange(ref hataAcik, 0);
            }
        }
    }
}

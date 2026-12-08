using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;

namespace Cikti
{
    internal static class Yerel
    {
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        public static extern bool DeleteFileW(string yol);

        /// <summary>İnternetten inmiş dosyanın "internetten geldi" işaretini kaldırır (Windows uyarısı çıkmasın).</summary>
        public static void IsaretiKaldir(string yol)
        {
            try { DeleteFileW(yol + ":Zone.Identifier"); } catch { }
        }
    }

    /// <summary>
    /// Program zaten açıkken gelen ikinci çalıştırma, isteğini açık olana iletir ("goster", "cik").
    /// Olayın adı 1.0.0 ("Çıktı Alıcı") ile aynıdır; komut onun klasörüne de yazılır ki eski sürüm de kapatılabilsin.
    /// </summary>
    internal static class Ipc
    {
        const string OlayAdi = "Local\\CiktiAlici_Komut";
        static string Dosya { get { return Path.Combine(Ayarlar.Klasor, "komut.txt"); } }

        public static bool Gonder(string komut)
        {
            try
            {
                Directory.CreateDirectory(Ayarlar.Klasor);
                File.WriteAllText(Dosya, komut);
                if (Directory.Exists(Ayarlar.EskiKlasor))
                    try { File.WriteAllText(Path.Combine(Ayarlar.EskiKlasor, "komut.txt"), komut); } catch { }
                using (EventWaitHandle e = EventWaitHandle.OpenExisting(OlayAdi)) e.Set();
                return true;
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Açık programa iletilemedi: " + ex.Message);
                return false;
            }
        }

        public static void Dinle(Action<string> isle)
        {
            try { File.Delete(Dosya); } catch { } // önceki çalıştırmadan kalan komut okunmasın
            var olay = new EventWaitHandle(false, EventResetMode.AutoReset, OlayAdi);
            var t = new Thread(delegate ()
            {
                while (true)
                {
                    olay.WaitOne();
                    string k = "";
                    try
                    {
                        k = File.ReadAllText(Dosya).Trim();
                        File.Delete(Dosya); // eski bir komut sonradan yeniden okunmasın
                    }
                    catch { }
                    try { isle(k); } catch { }
                }
            });
            t.IsBackground = true;
            t.Name = "Komut";
            t.Start();
        }
    }
}

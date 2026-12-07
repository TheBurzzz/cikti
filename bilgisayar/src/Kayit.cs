using System;
using System.Globalization;
using System.IO;
using System.Text;

namespace CiktiAlici
{
    /// <summary>%APPDATA%\CiktiAlici\kayit.txt dosyasına iş kaydı yazar (1 MB'ı geçince eskisini saklayıp yeniden başlar).</summary>
    internal static class Kayit
    {
        static readonly object kilit = new object();

        public static string Dosya { get { return Path.Combine(Ayarlar.Klasor, "kayit.txt"); } }

        public static void Yaz(string mesaj)
        {
            try
            {
                lock (kilit)
                {
                    Directory.CreateDirectory(Ayarlar.Klasor);
                    var f = new FileInfo(Dosya);
                    if (f.Exists && f.Length > 1024 * 1024)
                    {
                        string eski = Dosya + ".eski";
                        if (File.Exists(eski)) File.Delete(eski);
                        File.Move(Dosya, eski);
                    }
                    File.AppendAllText(Dosya, DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss", CultureInfo.InvariantCulture) + "  " + mesaj + "\r\n", new UTF8Encoding(false));
                }
            }
            catch { }
        }
    }
}

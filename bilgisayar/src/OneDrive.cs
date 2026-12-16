using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;

namespace Cikti
{
    /// <summary>
    /// Taramalar OneDrive'ın klasörüne kaydediliyorsa OneDrive'ın açık olmasını sağlar: kapalıysa arka planda başlatır
    /// (Windows açılınca, telefon klasörleri isteyince ve tarama kaydedilirken). OneDrive'ın ayarlarına dokunmaz;
    /// klasör yedekleme gibi şeyler açılmaz, OneDrive yalnızca kendi klasörünü eşitler.
    /// </summary>
    internal static class OneDrive
    {
        static readonly object kilit = new object();
        static DateTime sonDeneme = DateTime.MinValue;

        /// <summary>[klasor] OneDrive klasörünün içindeyse ve OneDrive kapalıysa başlatır. Başlattıysa true.</summary>
        public static bool GerekirseBaslat(string klasor)
        {
            try
            {
                if (string.IsNullOrEmpty(klasor) || !Icinde(klasor, Kokler())) return false;
                lock (kilit)
                {
                    if (Calisiyor()) return false;
                    // Yeni başlatıldıysa açılması birkaç saniye sürer: art arda tekrar başlatma.
                    if (DateTime.UtcNow - sonDeneme < TimeSpan.FromSeconds(30)) return false;
                    sonDeneme = DateTime.UtcNow;
                    string exe = ExeYolu();
                    if (exe == null)
                    {
                        Kayit.Yaz("OneDrive kapalı ama programı bulunamadı");
                        return false;
                    }
                    var bilgi = new ProcessStartInfo(exe, "/background")
                    {
                        UseShellExecute = false,
                        WorkingDirectory = Path.GetDirectoryName(exe),
                    };
                    using (Process.Start(bilgi)) { }
                    Kayit.Yaz("OneDrive kapalıydı, başlatıldı");
                    return true;
                }
            }
            catch (Exception ex)
            {
                Kayit.Yaz("OneDrive başlatılamadı: " + ex.Message);
                return false;
            }
        }

        /// <summary>OneDrive'ın eşitlediği klasörler (Windows ortam değişkenlerinden).</summary>
        static IEnumerable<string> Kokler()
        {
            foreach (string d in new[] { "OneDriveConsumer", "OneDrive", "OneDriveCommercial" })
            {
                string od = Environment.GetEnvironmentVariable(d);
                if (!string.IsNullOrEmpty(od)) yield return od;
            }
        }

        /// <summary>[klasor], köklerden birinin kendisi ya da içinde mi (büyük-küçük harf farkı gözetmeden).</summary>
        internal static bool Icinde(string klasor, IEnumerable<string> kokler)
        {
            string tam = Sonlu(Path.GetFullPath(klasor));
            foreach (string k in kokler)
            {
                if (string.IsNullOrEmpty(k)) continue;
                if (tam.StartsWith(Sonlu(Path.GetFullPath(k)), StringComparison.OrdinalIgnoreCase)) return true;
            }
            return false;
        }

        static string Sonlu(string yol)
        {
            return yol.TrimEnd(Path.DirectorySeparatorChar, Path.AltDirectorySeparatorChar) + Path.DirectorySeparatorChar;
        }

        static bool Calisiyor()
        {
            int oturum = Process.GetCurrentProcess().SessionId;
            bool acik = false;
            foreach (Process p in Process.GetProcessesByName("OneDrive"))
            {
                try { if (p.SessionId == oturum) acik = true; }
                catch { acik = true; }
                finally { p.Dispose(); }
            }
            return acik;
        }

        static string ExeYolu()
        {
            string[] adaylar =
            {
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Microsoft", "OneDrive", "OneDrive.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), "Microsoft OneDrive", "OneDrive.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), "Microsoft OneDrive", "OneDrive.exe"),
            };
            foreach (string a in adaylar)
                if (File.Exists(a)) return a;
            return null;
        }
    }
}

using System;
using System.Collections.Generic;
using System.Runtime.InteropServices;

namespace Cikti
{
    /// <summary>Yazdırma sırasında yazıcıda görülen sorun (önem sırasına göre değil).</summary>
    internal enum Sorun
    {
        Yok,
        KagitBitti,
        KagitSikisti,
        KapakAcik,
        Kapali,
        Hata,
        /// <summary>Yazıcı bir hata bildirmedi ama iş uzun süredir ilerlemiyor.</summary>
        Ilerlemiyor,
    }

    internal static class Sorunlar
    {
        /// <summary>Telefona giden kısa kod.</summary>
        public static string Kod(Sorun s)
        {
            switch (s)
            {
                case Sorun.KagitBitti: return "kagit-bitti";
                case Sorun.KagitSikisti: return "kagit-sikisti";
                case Sorun.KapakAcik: return "kapak";
                case Sorun.Kapali: return "kapali";
                case Sorun.Hata: return "hata";
                case Sorun.Ilerlemiyor: return "ilerlemiyor";
                default: return "";
            }
        }

        public static string Baslik(Sorun s)
        {
            switch (s)
            {
                case Sorun.KagitBitti: return "Kâğıt bitti";
                case Sorun.KagitSikisti: return "Kâğıt sıkıştı";
                case Sorun.KapakAcik: return "Yazıcının kapağı açık";
                case Sorun.Kapali: return "Yazıcı kapalı ya da bağlı değil";
                case Sorun.Hata: return "Yazıcı bekliyor";
                case Sorun.Ilerlemiyor: return "Yazıcı ilerlemiyor";
                default: return "";
            }
        }

        public static string Ipucu(Sorun s)
        {
            switch (s)
            {
                case Sorun.KagitBitti: return "Kâğıt koy ve yazıcının düğmesine bas; kalan sayfalar basılır.";
                case Sorun.KagitSikisti: return "Sıkışan kâğıdı çıkar ve yazıcının düğmesine bas.";
                case Sorun.KapakAcik: return "Kapağı kapat; yazdırma sürer.";
                case Sorun.Kapali: return "Yazıcıyı aç; iş sırada bekliyor.";
                case Sorun.Hata: return "Yazıcının ışıklarına ve kâğıda bak.";
                case Sorun.Ilerlemiyor: return "Kâğıdı ve yazıcının ışıklarını kontrol et.";
                default: return "";
            }
        }

        /// <summary>Hangi sorun daha önemli (iş bitince hangisinin söyleneceği için).</summary>
        public static int Onem(Sorun s)
        {
            switch (s)
            {
                case Sorun.KagitSikisti: return 6;
                case Sorun.KagitBitti: return 5;
                case Sorun.KapakAcik: return 4;
                case Sorun.Kapali: return 3;
                case Sorun.Hata: return 2;
                case Sorun.Ilerlemiyor: return 1;
                default: return 0;
            }
        }
    }

    /// <summary>Kuyruktaki işin bir anlık durumu.</summary>
    internal sealed class IsDurumu
    {
        /// <summary>İş hâlâ Windows'un yazdırma kuyruğunda.</summary>
        public bool Var;
        /// <summary>İş siliniyor ya da iptal edildi.</summary>
        public bool Siliniyor;
        /// <summary>Windows'un basıldı saydığı sayfa (yazıcıya gönderilen; kâğıda çıkandan biraz ileride olabilir).</summary>
        public int Basilan;
        public Sorun Sorun;
    }

    /// <summary>Kuyruğa gönderilmiş tek bir işin durumunu okur.</summary>
    internal interface IIsIzleyici
    {
        IsDurumu Oku();
    }

    /// <summary>
    /// Okunan durumlardan işin gidişini çıkarır (Windows'a bağlı değil, denenebilir):
    /// sorun başladı/bitti, iş bitti mi, yarım mı kaldı. İş kuyruktan silinerek çıktıysa yarım sayılır.
    /// </summary>
    internal sealed class IsTakibi
    {
        public int Toplam { get; private set; }
        public int Basilan { get; private set; }
        public Sorun SuAnkiSorun { get; private set; }
        /// <summary>
        /// İş boyunca görülen, sayfa kaybettirebilecek en önemli sorun ("ilerlemiyor" ve "kapalı" sayılmaz: iş sırada bekler).
        /// Yarım kalan işte, doğrulanmamış olsa da görülen en önemli sorun.
        /// </summary>
        public Sorun OlanSorun { get; private set; }
        public bool Bitti { get; private set; }
        public bool Yarim { get; private set; }

        /// <summary>Durum değişikliği (sorun çıktı ya da bitti) art arda bu kadar okumada görülürse sayılır: anlık dalgalanma uyarı vermesin.</summary>
        public const int Onay = 2;

        readonly TimeSpan ilerlemeSiniri;
        DateTime sonIlerleme;
        bool silindi;
        Sorun aday;
        int adaySayisi;
        Sorun gorulenEnOnemli;

        public IsTakibi(int toplam, DateTime simdi)
        {
            Toplam = Math.Max(0, toplam);
            sonIlerleme = simdi;
            // Sayfa başına yarım dakika ama en az 2 dakika: bu kadar süre kıpırdamazsa "ilerlemiyor".
            ilerlemeSiniri = TimeSpan.FromSeconds(Math.Max(120, Toplam * 30));
        }

        /// <summary>Yeni bir okuma işler; şu anki sorun değiştiyse ya da iş bittiyse true.</summary>
        public bool Isle(IsDurumu d, DateTime simdi)
        {
            if (Bitti) return false;
            if (d == null || !d.Var)
            {
                Bitti = true;
                Yarim = silindi;
                if (!Yarim) Basilan = Toplam;
                else if (OlanSorun == Sorun.Yok) OlanSorun = gorulenEnOnemli;
                SuAnkiSorun = Sorun.Yok;
                return true;
            }
            if (d.Basilan > Basilan)
            {
                Basilan = Toplam > 0 ? Math.Min(d.Basilan, Toplam) : d.Basilan;
                sonIlerleme = simdi;
            }
            if (d.Sorun != Sorun.Yok && Sorunlar.Onem(d.Sorun) > Sorunlar.Onem(gorulenEnOnemli)) gorulenEnOnemli = d.Sorun;
            if (d.Siliniyor) silindi = true;
            if (silindi) return false; // iptal ediliyor: sorun bitti ("devam") denmez, sonu beklenir
            Sorun s = d.Sorun;
            if (s != Sorun.Yok) sonIlerleme = simdi; // sorun giderilince süre yeniden başlasın
            else if (simdi - sonIlerleme > ilerlemeSiniri) s = Sorun.Ilerlemiyor;
            if (s == aday) adaySayisi++;
            else
            {
                aday = s;
                adaySayisi = 1;
            }
            if (s == SuAnkiSorun || adaySayisi < Onay) return false;
            SuAnkiSorun = s;
            if (s != Sorun.Ilerlemiyor && s != Sorun.Kapali && Sorunlar.Onem(s) > Sorunlar.Onem(OlanSorun)) OlanSorun = s;
            return true;
        }
    }

    /// <summary>Windows yazdırma kuyruğundaki işi (belge adıyla bulunur) ve yazıcının durumunu okur.</summary>
    internal sealed class WindowsIsIzleyici : IIsIzleyici
    {
        readonly string yazici;
        readonly string belge;
        int isNo = -1;

        public WindowsIsIzleyici(string yazici, string belge)
        {
            this.yazici = yazici;
            this.belge = belge;
        }

        public IsDurumu Oku()
        {
            IntPtr h;
            if (!OpenPrinter(yazici, out h, IntPtr.Zero)) throw new InvalidOperationException("yazıcı açılamadı (" + Marshal.GetLastWin32Error() + ")");
            try
            {
                int yd = YaziciDurumu(h);
                Is bulunan = null;
                foreach (Is i in Isler(h))
                {
                    if (isNo >= 0) { if (i.No == isNo) bulunan = i; }
                    else if (i.Belge == belge && (bulunan == null || i.No > bulunan.No)) bulunan = i;
                }
                if (bulunan == null) return new IsDurumu { Var = false };
                isNo = bulunan.No;
                return new IsDurumu
                {
                    Var = true,
                    Siliniyor = (bulunan.Durum & (JOB_STATUS_DELETING | JOB_STATUS_DELETED)) != 0,
                    Basilan = bulunan.Basilan,
                    Sorun = SorunBul(bulunan.Durum, yd),
                };
            }
            finally
            {
                ClosePrinter(h);
            }
        }

        static Sorun SorunBul(int isDurumu, int yaziciDurumu)
        {
            if ((yaziciDurumu & PRINTER_STATUS_PAPER_JAM) != 0) return Sorun.KagitSikisti;
            if ((yaziciDurumu & PRINTER_STATUS_PAPER_OUT) != 0 || (isDurumu & JOB_STATUS_PAPEROUT) != 0) return Sorun.KagitBitti;
            if ((yaziciDurumu & PRINTER_STATUS_DOOR_OPEN) != 0) return Sorun.KapakAcik;
            if ((yaziciDurumu & (PRINTER_STATUS_OFFLINE | PRINTER_STATUS_NOT_AVAILABLE)) != 0 || (isDurumu & JOB_STATUS_OFFLINE) != 0) return Sorun.Kapali;
            if ((yaziciDurumu & (PRINTER_STATUS_ERROR | PRINTER_STATUS_PAPER_PROBLEM | PRINTER_STATUS_USER_INTERVENTION)) != 0
                || (isDurumu & (JOB_STATUS_ERROR | JOB_STATUS_USER_INTERVENTION | JOB_STATUS_BLOCKED_DEVQ)) != 0) return Sorun.Hata;
            return Sorun.Yok;
        }

        sealed class Is
        {
            public int No;
            public string Belge;
            public int Durum;
            public int Basilan;
        }

        static int YaziciDurumu(IntPtr h)
        {
            int gerek;
            GetPrinter(h, 6, IntPtr.Zero, 0, out gerek);
            if (gerek <= 0) return 0;
            IntPtr b = Marshal.AllocHGlobal(gerek);
            try
            {
                if (!GetPrinter(h, 6, b, gerek, out gerek)) return 0;
                return Marshal.ReadInt32(b); // PRINTER_INFO_6.dwStatus
            }
            finally
            {
                Marshal.FreeHGlobal(b);
            }
        }

        static List<Is> Isler(IntPtr h)
        {
            var liste = new List<Is>();
            int gerek, adet;
            EnumJobs(h, 0, 255, 1, IntPtr.Zero, 0, out gerek, out adet);
            if (gerek <= 0) return liste;
            IntPtr b = Marshal.AllocHGlobal(gerek);
            try
            {
                if (!EnumJobs(h, 0, 255, 1, b, gerek, out gerek, out adet)) return liste;
                int boy = Marshal.SizeOf(typeof(JOB_INFO_1));
                for (int i = 0; i < adet; i++)
                {
                    var j = (JOB_INFO_1)Marshal.PtrToStructure(new IntPtr(b.ToInt64() + (long)i * boy), typeof(JOB_INFO_1));
                    liste.Add(new Is
                    {
                        No = j.JobId,
                        Belge = j.pDocument != IntPtr.Zero ? Marshal.PtrToStringUni(j.pDocument) : "",
                        Durum = j.Status,
                        Basilan = j.PagesPrinted,
                    });
                }
            }
            finally
            {
                Marshal.FreeHGlobal(b);
            }
            return liste;
        }

        const int JOB_STATUS_ERROR = 0x2;
        const int JOB_STATUS_DELETING = 0x4;
        const int JOB_STATUS_OFFLINE = 0x20;
        const int JOB_STATUS_PAPEROUT = 0x40;
        const int JOB_STATUS_DELETED = 0x100;
        const int JOB_STATUS_BLOCKED_DEVQ = 0x200;
        const int JOB_STATUS_USER_INTERVENTION = 0x400;

        const int PRINTER_STATUS_ERROR = 0x2;
        const int PRINTER_STATUS_PAPER_JAM = 0x8;
        const int PRINTER_STATUS_PAPER_OUT = 0x10;
        const int PRINTER_STATUS_PAPER_PROBLEM = 0x40;
        const int PRINTER_STATUS_OFFLINE = 0x80;
        const int PRINTER_STATUS_NOT_AVAILABLE = 0x1000;
        const int PRINTER_STATUS_USER_INTERVENTION = 0x100000;
        const int PRINTER_STATUS_DOOR_OPEN = 0x400000;

        [StructLayout(LayoutKind.Sequential)]
        struct SYSTEMTIME
        {
            public short wYear, wMonth, wDayOfWeek, wDay, wHour, wMinute, wSecond, wMilliseconds;
        }

        [StructLayout(LayoutKind.Sequential)]
        struct JOB_INFO_1
        {
            public int JobId;
            public IntPtr pPrinterName;
            public IntPtr pMachineName;
            public IntPtr pUserName;
            public IntPtr pDocument;
            public IntPtr pDatatype;
            public IntPtr pStatus;
            public int Status;
            public int Priority;
            public int Position;
            public int TotalPages;
            public int PagesPrinted;
            public SYSTEMTIME Submitted;
        }

        [DllImport("winspool.drv", EntryPoint = "OpenPrinterW", CharSet = CharSet.Unicode, SetLastError = true)]
        static extern bool OpenPrinter(string pPrinterName, out IntPtr phPrinter, IntPtr pDefault);

        [DllImport("winspool.drv", SetLastError = true)]
        static extern bool ClosePrinter(IntPtr hPrinter);

        [DllImport("winspool.drv", EntryPoint = "EnumJobsW", CharSet = CharSet.Unicode, SetLastError = true)]
        static extern bool EnumJobs(IntPtr hPrinter, int firstJob, int noJobs, int level, IntPtr pJob, int cbBuf, out int pcbNeeded, out int pcReturned);

        [DllImport("winspool.drv", EntryPoint = "GetPrinterW", CharSet = CharSet.Unicode, SetLastError = true)]
        static extern bool GetPrinter(IntPtr hPrinter, int level, IntPtr pPrinter, int cbBuf, out int pcbNeeded);
    }
}

namespace Cikti
{
    /// <summary>"1-3, 5" gibi sayfa listeleri (tekrar yazdırırken).</summary>
    internal static class SayfaAraligi
    {
        /// <summary>1..[n] içinde sıralı, tekrarsız sayfa numaraları; yazım yanlışsa null.</summary>
        public static List<int> Coz(string metin, int n)
        {
            var sonuc = new List<int>();
            if (string.IsNullOrWhiteSpace(metin)) return null;
            foreach (string parca0 in metin.Split(new[] { ',', ';', ' ' }, StringSplitOptions.RemoveEmptyEntries))
            {
                string parca = parca0.Trim();
                int a, b;
                int tire = parca.IndexOf('-');
                if (tire < 0)
                {
                    if (!int.TryParse(parca, out a)) return null;
                    b = a;
                }
                else if (!int.TryParse(parca.Substring(0, tire), out a) || !int.TryParse(parca.Substring(tire + 1), out b)) return null;
                if (a < 1 || b > n || a > b) return null;
                for (int i = a; i <= b; i++) if (!sonuc.Contains(i)) sonuc.Add(i);
            }
            sonuc.Sort();
            return sonuc.Count > 0 ? sonuc : null;
        }

        /// <summary>
        /// Yarım kalan işte kalan sayfalar: [basilan] kâğıt (kopyalar dahil) basılmışsa sıradaki sayfadan sona.
        /// [n] işin sayfa sayısı (kopyasız).
        /// </summary>
        public static string Kalan(int basilan, int n)
        {
            if (n <= 0) return "";
            int bas = basilan % n + 1;
            if (bas == 1) return n == 1 ? "1" : "1-" + n;
            return bas == n ? n.ToString() : bas + "-" + n;
        }
    }
}

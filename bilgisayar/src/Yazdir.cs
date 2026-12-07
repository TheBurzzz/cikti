using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Printing;
using System.IO;

namespace CiktiAlici
{
    /// <summary>
    /// Telefondan gelen sayfaları Windows yazıcısına basar. Sayfalar telefonda zaten dikey A4'e
    /// oturtulmuş (yatay sayfalar döndürülmüş) resimlerdir; burada kâğıdın tamamına bire bir yerleştirilir.
    /// </summary>
    internal sealed class WindowsYazici : IYazici
    {
        readonly string ad;

        public WindowsYazici(string ad) { this.ad = ad ?? ""; }

        public string Ad { get { return ad; } }

        public bool Var
        {
            get
            {
                if (ad.Length == 0) return false;
                try { return new PrinterSettings { PrinterName = ad }.IsValid; }
                catch { return false; }
            }
        }

        public static List<string> Liste()
        {
            var l = new List<string>();
            try { foreach (string p in PrinterSettings.InstalledPrinters) l.Add(p); }
            catch (Exception ex) { Kayit.Yaz("Yazıcılar listelenemedi: " + ex.Message); }
            return l;
        }

        public static string Varsayilan()
        {
            try { return new PrinterSettings().PrinterName ?? ""; }
            catch { return ""; }
        }

        /// <summary>Kayıtlı yazıcı varsa o; yoksa adında L3260, sonra EPSON geçen; o da yoksa Windows'un varsayılanı.</summary>
        public static string Sec(string kayitli)
        {
            List<string> l = Liste();
            if (!string.IsNullOrEmpty(kayitli) && l.Contains(kayitli)) return kayitli;
            foreach (string p in l) if (p.IndexOf("L3260", StringComparison.OrdinalIgnoreCase) >= 0) return p;
            foreach (string p in l)
                if (p.IndexOf("EPSON", StringComparison.OrdinalIgnoreCase) >= 0 && p.IndexOf("FAX", StringComparison.OrdinalIgnoreCase) < 0) return p;
            return Varsayilan();
        }

        public void Yazdir(string isAdi, IList<byte[]> sayfalar, int kopya, bool renkli)
        {
            var akislar = new List<MemoryStream>();
            var resimler = new List<Image>();
            try
            {
                foreach (byte[] s in sayfalar)
                {
                    var m = new MemoryStream(s);
                    akislar.Add(m);
                    resimler.Add(Image.FromStream(m));
                }
                using (var pd = new PrintDocument())
                {
                    pd.PrinterSettings.PrinterName = ad;
                    if (!pd.PrinterSettings.IsValid) throw new Exception("yazıcı bulunamadı: " + ad);
                    pd.DocumentName = "Çıktı - " + isAdi;
                    pd.PrintController = new StandardPrintController();
                    pd.PrinterSettings.Copies = 1;
                    pd.DefaultPageSettings.Landscape = false;
                    pd.DefaultPageSettings.Color = renkli && pd.PrinterSettings.SupportsColor;
                    foreach (PaperSize ps in pd.PrinterSettings.PaperSizes)
                    {
                        if (ps.Kind == PaperKind.A4)
                        {
                            pd.DefaultPageSettings.PaperSize = ps;
                            break;
                        }
                    }
                    pd.DefaultPageSettings.Margins = new Margins(0, 0, 0, 0);
                    pd.OriginAtMargins = false;

                    int sira = 0;
                    int toplam = resimler.Count * Math.Max(1, kopya);
                    pd.PrintPage += delegate (object o, PrintPageEventArgs e)
                    {
                        Image r = resimler[sira % resimler.Count];
                        Graphics g = e.Graphics;
                        g.InterpolationMode = InterpolationMode.HighQualityBicubic;
                        g.PixelOffsetMode = PixelOffsetMode.HighQuality;
                        g.SmoothingMode = SmoothingMode.HighQuality;
                        // Çizim, yazdırılabilir alanın köşesinden başlar: kâğıdın tamamını kaplamak için sert kenarlar kadar geri kaydır.
                        Rectangle kagit = e.PageBounds;
                        float hx = e.PageSettings.HardMarginX, hy = e.PageSettings.HardMarginY;
                        g.DrawImage(r, new RectangleF(-hx, -hy, kagit.Width, kagit.Height));
                        sira++;
                        e.HasMorePages = sira < toplam;
                    };
                    pd.Print();
                }
            }
            finally
            {
                foreach (Image r in resimler) r.Dispose();
                foreach (MemoryStream m in akislar) m.Dispose();
            }
        }
    }
}

using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Drawing.Printing;
using System.IO;

namespace Cikti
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

        public IIsIzleyici Yazdir(string isAdi, IList<byte[]> sayfalar, int kopya, bool renkli, Sigdirma sigdir)
        {
            string belgeAdi = "Çıktı - " + isAdi + " · " + DateTime.Now.ToString("HH:mm:ss");
            var akislar = new List<MemoryStream>();
            var resimler = new List<Image>();
            try
            {
                foreach (byte[] s in sayfalar)
                {
                    var m = new MemoryStream(s);
                    akislar.Add(m);
                    Image r = Image.FromStream(m);
                    // Taramada yatay sayfa dikey kâğıda döndürülür (telefondaki "yatay sayfaları çevir" ayarıyla).
                    if (sigdir != null && r.Width > r.Height)
                        r.RotateFlip(sigdir.Sola ? RotateFlipType.Rotate270FlipNone : RotateFlipType.Rotate90FlipNone);
                    resimler.Add(r);
                }
                using (var pd = new PrintDocument())
                {
                    pd.PrinterSettings.PrinterName = ad;
                    if (!pd.PrinterSettings.IsValid) throw new Exception("yazıcı bulunamadı: " + ad);
                    pd.DocumentName = belgeAdi;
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
                        if (sigdir == null)
                            g.DrawImage(r, new RectangleF(-hx, -hy, kagit.Width, kagit.Height));
                        else
                            g.DrawImage(r, Sigdir(sigdir, r.Width, r.Height, kagit.Width, kagit.Height, -hx, -hy));
                        sira++;
                        e.HasMorePages = sira < toplam;
                    };
                    pd.Print();
                }
                // Kuyruktaki iş belge adıyla bulunur (saat, aynı adlı önceki işlerle karışmasın diye).
                return new WindowsIsIzleyici(ad, belgeAdi);
            }
            finally
            {
                foreach (Image r in resimler) r.Dispose();
                foreach (MemoryStream m in akislar) m.Dispose();
            }
        }

        /// <summary>
        /// Taranmış sayfanın kâğıttaki yeri (kâğıt birimiyle): yatay sayfa döndürülmüş sayılır,
        /// kenar boşlukları içinde en büyük boyda ve ortada. Döndürme, resim çizilmeden önce yapılır.
        /// </summary>
        public static RectangleF Sigdir(Sigdirma s, int resimG, int resimY, float kagitG, float kagitY, float ox, float oy)
        {
            float kenar = s.KenarMm / 25.4f * 100f; // kâğıt birimi: inçin yüzde biri
            float alanG = Math.Max(1, kagitG - 2 * kenar), alanY = Math.Max(1, kagitY - 2 * kenar);
            float olcek = Math.Min(alanG / resimG, alanY / resimY);
            float g = resimG * olcek, y = resimY * olcek;
            return new RectangleF(ox + kenar + (alanG - g) / 2, oy + kenar + (alanY - y) / 2, g, y);
        }
    }
}

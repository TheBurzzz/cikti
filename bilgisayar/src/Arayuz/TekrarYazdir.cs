using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.IO;
using System.Threading;
using System.Windows.Forms;

namespace Cikti
{
    /// <summary>
    /// Son işlerden birinin sayfalarını yeniden yazdırma (ör. kâğıt sıkışıp yarım kaldıysa). Sayfalar küçük görselleri ve
    /// numaralarıyla görünür, tıklayınca seçilir; yarım kalan işte eksik sayfalar seçili gelir.
    /// </summary>
    internal sealed class TekrarYazdirPenceresi : Form
    {
        const int Sutun = 4;
        const float Bosluk = 12;

        readonly Baglam baglam;
        readonly IsKaydi kayit;
        readonly IList<byte[]> sayfalar;
        readonly float o;
        readonly NumericUpDown kopya = new NumericUpDown();
        readonly Button yazdir;
        readonly List<SayfaKutusu> kutular = new List<SayfaKutusu>();
        volatile bool kapandi;

        public TekrarYazdirPenceresi(Baglam baglam, IsKaydi kayit)
        {
            this.baglam = baglam;
            this.kayit = kayit;
            sayfalar = kayit.Sayfalar ?? new List<byte[]>();
            int n = sayfalar.Count;
            AutoScaleMode = AutoScaleMode.None;
            o = DeviceDpi / 96f;
            Text = "Tekrar yazdır";
            Icon = Tema.Simge;
            BackColor = Tema.Arka;
            Font = Tema.Yazi(9.5f);
            FormBorderStyle = FormBorderStyle.FixedDialog;
            MaximizeBox = false;
            MinimizeBox = false;
            ShowInTaskbar = false;
            StartPosition = FormStartPosition.CenterParent;

            // Sayfalar 4 sütun; kaydırma çubuğu çıkınca da 4 sütun sığsın.
            int alanG = P(Sutun * (SayfaKutusu.Genislik + Bosluk)) + SystemInformation.VerticalScrollBarWidth;
            float g = alanG / o;

            Etiket(kayit.Ad, Tema.Yari(11f), Tema.YaziRengi, 20, 16, g);
            string bilgi = n + " sayfa";
            if (kayit.Kopya > 1) bilgi += " × " + kayit.Kopya + " kopya";
            if (kayit.Yarim) bilgi += " · yarım kaldı (" + kayit.Basilan + "/" + kayit.Sayfa + " basıldı)";
            Etiket(bilgi, Tema.Yazi(9f), kayit.Yarim ? Tema.Hata : Tema.Soluk, 20, 44, g);
            Etiket(kayit.Yarim ? "Eksik sayfalar seçili. Değiştirmek için sayfaya tıkla." : "Yazdırılacak sayfalara tıkla.",
                Tema.Yazi(9.5f), Tema.YaziRengi, 20, 76, g - 140);
            Bag("Hepsi", 20 + g - 136, 76, 64, delegate { HepsiniSec(true); });
            Bag("Hiçbiri", 20 + g - 68, 76, 68, delegate { HepsiniSec(false); });

            // En çok iki sıra tam görünür; daha çoksa üçüncü sıranın ucu görünür ki kaydırılabildiği anlaşılsın.
            int satir = (n + Sutun - 1) / Sutun;
            float sira = SayfaKutusu.Yukseklik + Bosluk;
            float alanY = satir <= 2 ? Math.Max(1, satir) * sira : 2.4f * sira;
            var alan = new FlowLayoutPanel
            {
                AutoScroll = true, WrapContents = true, BackColor = Tema.Arka, Padding = Padding.Empty, Margin = Padding.Empty,
                Bounds = new Rectangle(P(20), P(104), alanG, P(alanY)),
            };
            List<int> ilk = kayit.Yarim ? SayfaAraligi.Coz(SayfaAraligi.Kalan(kayit.Basilan, n), n) : null;
            for (int i = 0; i < n; i++)
            {
                var k = new SayfaKutusu(i + 1, o)
                {
                    Secili = ilk == null || ilk.Contains(i + 1),
                    Margin = new Padding(0, 0, P(Bosluk), P(Bosluk)),
                };
                k.Degisti += delegate { Guncelle(); };
                kutular.Add(k);
                alan.Controls.Add(k);
            }
            Controls.Add(alan);

            float alt = 104 + alanY + 6;
            Etiket("Kopya", Tema.Yazi(9.5f), Tema.YaziRengi, 20, alt + 5, 60);
            kopya.Minimum = 1;
            kopya.Maximum = 20;
            kopya.Value = 1;
            kopya.Font = Tema.Yazi(10.5f);
            kopya.Bounds = Kutu(80, alt + 1, 64, 26);
            Controls.Add(kopya);

            yazdir = new Button { Font = Tema.Yari(9.5f), FlatStyle = FlatStyle.Flat, ForeColor = Color.White };
            yazdir.FlatAppearance.BorderSize = 0;
            yazdir.Bounds = Kutu(20 + g - 92 - 8 - 128, alt, 128, 32);
            yazdir.Click += delegate { Yazdir(); };
            Controls.Add(yazdir);
            var vazgec = new Button { Text = "Vazgeç", Font = Tema.Yazi(9.5f), FlatStyle = FlatStyle.Flat, ForeColor = Tema.Vurgu };
            vazgec.FlatAppearance.BorderColor = Tema.Vurgu;
            vazgec.Bounds = Kutu(20 + g - 92, alt, 92, 32);
            vazgec.Click += delegate { Close(); };
            Controls.Add(vazgec);
            AcceptButton = yazdir;
            CancelButton = vazgec;
            Guncelle();

            ClientSize = new Size(P(40) + alanG, P(alt + 32 + 18));
        }

        int P(float v) { return (int)Math.Round(v * o); }

        Rectangle Kutu(float x, float y, float g, float h) { return new Rectangle(P(x), P(y), P(g), P(h)); }

        void Etiket(string metin, Font f, Color renk, float x, float y, float g)
        {
            var l = new Label
            {
                Text = metin, Font = f, ForeColor = renk, BackColor = Tema.Arka, AutoSize = false, AutoEllipsis = true,
                Bounds = Kutu(x, y, g, 22),
            };
            Controls.Add(l);
        }

        /// <summary>Tıklanınca [tikla]: turuncu, üzerine gelince altı çizili yazı.</summary>
        void Bag(string metin, float x, float y, float g, Action tikla)
        {
            Font duz = Tema.Yazi(9.5f), cizgili = new Font(duz, FontStyle.Underline);
            var l = new Label
            {
                Text = metin, Font = duz, ForeColor = Tema.Vurgu, BackColor = Tema.Arka, AutoSize = false,
                TextAlign = ContentAlignment.TopRight, Cursor = Cursors.Hand, Bounds = Kutu(x, y, g, 22),
            };
            l.MouseEnter += delegate { l.Font = cizgili; };
            l.MouseLeave += delegate { l.Font = duz; };
            l.Click += delegate { tikla(); };
            Controls.Add(l);
        }

        void HepsiniSec(bool secili)
        {
            foreach (SayfaKutusu k in kutular) k.Secili = secili;
            Guncelle();
        }

        void Guncelle()
        {
            int c = 0;
            foreach (SayfaKutusu k in kutular) if (k.Secili) c++;
            yazdir.Text = c > 0 ? "Yazdır (" + c + ")" : "Sayfa seç";
            yazdir.Enabled = c > 0;
            yazdir.BackColor = c > 0 ? Tema.Vurgu : Tema.Cizgi;
            yazdir.ForeColor = c > 0 ? Color.White : Tema.Soluk;
        }

        protected override void OnShown(EventArgs e)
        {
            base.OnShown(e);
            // Küçük görseller arka planda üretilir (sayfa başına ~0,1 sn), pencere beklemez.
            int g = kutular.Count > 0 ? kutular[0].SayfaAlani.Width : 0, y = kutular.Count > 0 ? kutular[0].SayfaAlani.Height : 0;
            var veriler = new List<byte[]>(sayfalar);
            Sigdirma sd = kayit.Sigdir;
            ThreadPool.QueueUserWorkItem(delegate
            {
                for (int i = 0; i < veriler.Count && !kapandi; i++)
                {
                    Bitmap b = null;
                    try { b = SayfaKutusu.KucukUret(veriler[i], sd, g, y); }
                    catch (Exception ex) { Kayit.Yaz("Küçük görsel üretilemedi: " + ex.Message); }
                    SayfaKutusu k = kutular[i];
                    try { BeginInvoke((Action)delegate { if (kapandi || k.IsDisposed) { if (b != null) b.Dispose(); } else k.KucukKoy(b); }); }
                    catch
                    {
                        if (b != null) b.Dispose();
                        return;
                    }
                }
            });
        }

        protected override void OnFormClosed(FormClosedEventArgs e)
        {
            kapandi = true;
            base.OnFormClosed(e);
        }

        void Yazdir()
        {
            var secili = new List<int>();
            foreach (SayfaKutusu k in kutular) if (k.Secili) secili.Add(k.No);
            if (secili.Count == 0) return;
            baglam.Alici.TekrarYazdir(kayit, secili, (int)kopya.Value);
            Close();
        }
    }

    /// <summary>Tekrar yazdırma penceresindeki sayfa: küçük görsel, seçim işareti ve "Sayfa N".</summary>
    internal sealed class SayfaKutusu : Control
    {
        public const float Genislik = 104;
        public const float SayfaBoyu = Genislik * 297f / 210f;
        const float YaziBoyu = 26;
        public const float Yukseklik = SayfaBoyu + YaziBoyu;

        readonly float o;
        Bitmap kucuk;
        bool secili, yuklendi;

        public event EventHandler Degisti;

        public SayfaKutusu(int no, float o)
        {
            No = no;
            this.o = o;
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint |
                ControlStyles.ResizeRedraw, true);
            SetStyle(ControlStyles.Selectable, false);
            Size = new Size(P(Genislik), P(Yukseklik));
            BackColor = Tema.Arka;
            Cursor = Cursors.Hand;
        }

        /// <summary>1'den başlayan sayfa numarası.</summary>
        public int No { get; private set; }

        /// <summary>Görselin çizildiği alan (kenar çizgisi içinde).</summary>
        public Rectangle SayfaAlani { get { return new Rectangle(0, 0, P(Genislik), P(SayfaBoyu)); } }

        public bool Secili
        {
            get { return secili; }
            set
            {
                if (secili == value) return;
                secili = value;
                Invalidate();
            }
        }

        /// <summary>Üretilen küçük görseli koyar ([b] null ise görsel üretilemedi).</summary>
        public void KucukKoy(Bitmap b)
        {
            if (kucuk != null) kucuk.Dispose();
            kucuk = b;
            yuklendi = true;
            Invalidate();
        }

        int P(float v) { return (int)Math.Round(v * o); }

        protected override void OnClick(EventArgs e)
        {
            base.OnClick(e);
            Secili = !Secili;
            EventHandler d = Degisti;
            if (d != null) d(this, EventArgs.Empty);
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            g.InterpolationMode = InterpolationMode.HighQualityBicubic;
            g.PixelOffsetMode = PixelOffsetMode.HighQuality;
            float kalin = (secili ? 2.5f : 1f) * o;
            var sayfa = new RectangleF(kalin / 2, kalin / 2, Width - kalin, P(SayfaBoyu) - kalin);
            using (GraphicsPath yol = Tema.Yuvarlak(sayfa, 6 * o))
            {
                g.FillPath(Brushes.White, yol);
                if (kucuk != null)
                {
                    GraphicsState st = g.Save();
                    g.SetClip(yol);
                    g.DrawImage(kucuk, sayfa);
                    g.Restore(st);
                }
                else
                {
                    TextRenderer.DrawText(g, yuklendi ? "görsel yok" : "…", Font, Rectangle.Round(sayfa), Tema.Soluk,
                        TextFormatFlags.HorizontalCenter | TextFormatFlags.VerticalCenter);
                }
                if (!secili)
                    using (var b = new SolidBrush(Color.FromArgb(140, 255, 255, 255))) g.FillPath(b, yol);
                using (var p = new Pen(secili ? Tema.Vurgu : Color.FromArgb(214, 202, 195), kalin)) g.DrawPath(p, yol);
            }

            float d = 20 * o;
            var daire = new RectangleF(Width - d - 6 * o, 6 * o, d, d);
            if (secili)
            {
                using (var b = new SolidBrush(Tema.Vurgu)) g.FillEllipse(b, daire);
                using (var p = new Pen(Color.White, 2f * o) { StartCap = LineCap.Round, EndCap = LineCap.Round, LineJoin = LineJoin.Round })
                {
                    g.DrawLines(p, new[]
                    {
                        new PointF(daire.X + d * 0.28f, daire.Y + d * 0.52f),
                        new PointF(daire.X + d * 0.44f, daire.Y + d * 0.68f),
                        new PointF(daire.X + d * 0.74f, daire.Y + d * 0.36f),
                    });
                }
            }
            else
            {
                g.FillEllipse(Brushes.White, daire);
                using (var p = new Pen(Tema.Soluk, 1.5f * o)) g.DrawEllipse(p, daire);
            }

            var yazi = new Rectangle(0, P(SayfaBoyu + 4), Width, P(YaziBoyu - 4));
            using (Font f = secili ? Tema.Yari(9f) : Tema.Yazi(9f))
                TextRenderer.DrawText(g, "Sayfa " + No, f, yazi, secili ? Tema.Vurgu : Tema.Soluk,
                    TextFormatFlags.HorizontalCenter | TextFormatFlags.Top | TextFormatFlags.NoPadding);
        }

        protected override void Dispose(bool disposing)
        {
            if (disposing && kucuk != null)
            {
                kucuk.Dispose();
                kucuk = null;
            }
            base.Dispose(disposing);
        }

        /// <summary>
        /// Sayfanın kâğıda basıldığı gibi küçük görseli (beyaz A4 üzerinde, [g]×[y] piksel). Taramada yatay sayfa
        /// yazdırmadaki gibi döndürülüp kenar boşluklarıyla yerleştirilir.
        /// </summary>
        public static Bitmap KucukUret(byte[] veri, Sigdirma sigdir, int g, int y)
        {
            using (var m = new MemoryStream(veri))
            using (Image r = Image.FromStream(m))
            {
                if (sigdir != null && r.Width > r.Height)
                    r.RotateFlip(sigdir.Sola ? RotateFlipType.Rotate270FlipNone : RotateFlipType.Rotate90FlipNone);
                var b = new Bitmap(Math.Max(1, g), Math.Max(1, y));
                using (Graphics gr = Graphics.FromImage(b))
                {
                    gr.Clear(Color.White);
                    gr.InterpolationMode = InterpolationMode.HighQualityBicubic;
                    gr.PixelOffsetMode = PixelOffsetMode.HighQuality;
                    gr.SmoothingMode = SmoothingMode.HighQuality;
                    if (sigdir == null)
                    {
                        gr.DrawImage(r, new Rectangle(0, 0, b.Width, b.Height));
                    }
                    else
                    {
                        // Kâğıt birimiyle (inçin yüzde biri) A4: 827 × 1169.
                        RectangleF k = WindowsYazici.Sigdir(sigdir, r.Width, r.Height, 827f, 1169f, 0, 0);
                        float ox = b.Width / 827f, oy = b.Height / 1169f;
                        gr.DrawImage(r, new RectangleF(k.X * ox, k.Y * oy, k.Width * ox, k.Height * oy));
                    }
                }
                return b;
            }
        }
    }
}

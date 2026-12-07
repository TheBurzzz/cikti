using System;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;

namespace CiktiAlici
{
    /// <summary>Renkler, yazı tipleri ve çizim yardımcıları. Çıktı'nın rengi turuncu (telefondaki uygulamayla aynı).</summary>
    internal static class Tema
    {
        public static readonly Color Arka = Color.FromArgb(251, 248, 246);
        public static readonly Color KartRengi = Color.White;
        public static readonly Color YaziRengi = Color.FromArgb(32, 26, 23);
        public static readonly Color Soluk = Color.FromArgb(110, 98, 92);
        public static readonly Color Cizgi = Color.FromArgb(236, 226, 220);
        public static readonly Color Vurgu = Color.FromArgb(217, 83, 10);
        public static readonly Color VurguKoyu = Color.FromArgb(180, 64, 4);
        public static readonly Color VurguAcik = Color.FromArgb(255, 226, 210);
        public static readonly Color Basari = Color.FromArgb(46, 125, 50);
        public static readonly Color Uyari = Color.FromArgb(178, 106, 0);
        public static readonly Color Hata = Color.FromArgb(198, 40, 40);

        public static Font Yazi(float boy) { return new Font("Segoe UI", boy, FontStyle.Regular); }
        public static Font Yari(float boy) { return new Font("Segoe UI Semibold", boy, FontStyle.Regular); }
        public static Font Kalin(float boy) { return new Font("Segoe UI", boy, FontStyle.Bold); }

        public static GraphicsPath Yuvarlak(RectangleF r, float yaricap)
        {
            var p = new GraphicsPath();
            float d = Math.Min(yaricap * 2, Math.Min(r.Width, r.Height));
            if (d < 1f)
            {
                p.AddRectangle(r);
                return p;
            }
            p.AddArc(r.X, r.Y, d, d, 180, 90);
            p.AddArc(r.Right - d, r.Y, d, d, 270, 90);
            p.AddArc(r.Right - d, r.Bottom - d, d, d, 0, 90);
            p.AddArc(r.X, r.Bottom - d, d, d, 90, 90);
            p.CloseFigure();
            return p;
        }

        /// <summary>Logo: turuncu kare içinde beyaz yazıcı (telefondaki simgeyle aynı çizim).</summary>
        public static void LogoCiz(Graphics g, RectangleF r)
        {
            g.SmoothingMode = SmoothingMode.AntiAlias;
            float s = Math.Min(r.Width, r.Height);
            using (GraphicsPath yol = Yuvarlak(r, s * 0.24f))
            using (var b = new LinearGradientBrush(r, Color.FromArgb(240, 112, 40), Color.FromArgb(206, 74, 6), 90f))
                g.FillPath(b, yol);
            // 108 birimlik simge ızgarası → r
            Func<float, float> X = v => r.X + (v - 14f) / 80f * r.Width;
            Func<float, float> Y = v => r.Y + (v - 14f) / 80f * r.Height;
            using (var kagit = new SolidBrush(Color.FromArgb(255, 224, 204)))
                g.FillRectangle(kagit, X(40), Y(28), X(68) - X(40), Y(44) - Y(28));
            using (var beyaz = new SolidBrush(Color.White))
            using (GraphicsPath govde = Yuvarlak(new RectangleF(X(28), Y(40), X(80) - X(28), Y(68) - Y(40)), s * 6f / 80f))
                g.FillPath(beyaz, govde);
            using (var koyu = new SolidBrush(Color.FromArgb(154, 58, 6)))
                g.FillRectangle(koyu, X(36), Y(57), X(72) - X(36), Y(61) - Y(57));
            using (var beyaz = new SolidBrush(Color.White))
                g.FillRectangle(beyaz, X(40), Y(59), X(68) - X(40), Y(82) - Y(59));
            using (var turuncu = new SolidBrush(Color.FromArgb(226, 88, 11)))
            {
                g.FillRectangle(turuncu, X(44), Y(66), X(64) - X(44), Y(68.5f) - Y(66));
                g.FillRectangle(turuncu, X(44), Y(72), X(58) - X(44), Y(74.5f) - Y(72));
                float rr = r.Width * 2.5f / 80f;
                g.FillEllipse(turuncu, X(72) - rr, Y(49) - rr, 2 * rr, 2 * rr);
            }
        }

        static Icon simge;
        public static Icon Simge
        {
            get
            {
                if (simge == null)
                {
                    try { simge = Icon.ExtractAssociatedIcon(Application.ExecutablePath); }
                    catch { simge = SystemIcons.Application; }
                }
                return simge;
            }
        }
    }

    /// <summary>Beyaz, yuvarlak köşeli kart.</summary>
    internal class Kart : Panel
    {
        public Kart()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.ResizeRedraw, true);
            BackColor = Tema.Arka;
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Graphics g = e.Graphics;
            g.SmoothingMode = SmoothingMode.AntiAlias;
            var r = new RectangleF(0.5f, 0.5f, Width - 1.5f, Height - 1.5f);
            float yaricap = 14f * DeviceDpi / 96f;
            using (GraphicsPath yol = Tema.Yuvarlak(r, yaricap))
            {
                using (var b = new SolidBrush(Tema.KartRengi)) g.FillPath(b, yol);
                using (var p = new Pen(Tema.Cizgi)) g.DrawPath(p, yol);
            }
            base.OnPaint(e);
        }
    }

    internal sealed class LogoKutusu : Control
    {
        public LogoKutusu()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.ResizeRedraw | ControlStyles.SupportsTransparentBackColor, true);
            BackColor = Color.Transparent;
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            Tema.LogoCiz(e.Graphics, new RectangleF(0, 0, Width - 1, Height - 1));
        }
    }

    /// <summary>Durum noktası.</summary>
    internal sealed class Nokta : Control
    {
        Color renk = Tema.Soluk;

        public Nokta()
        {
            SetStyle(ControlStyles.AllPaintingInWmPaint | ControlStyles.OptimizedDoubleBuffer | ControlStyles.UserPaint | ControlStyles.SupportsTransparentBackColor, true);
            BackColor = Color.Transparent;
        }

        public Color Renk
        {
            get { return renk; }
            set { renk = value; Invalidate(); }
        }

        protected override void OnPaint(PaintEventArgs e)
        {
            e.Graphics.SmoothingMode = SmoothingMode.AntiAlias;
            using (var b = new SolidBrush(renk)) e.Graphics.FillEllipse(b, 0, 0, Width - 1, Height - 1);
        }
    }
}

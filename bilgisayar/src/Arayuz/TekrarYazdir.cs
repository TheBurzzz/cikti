using System;
using System.Collections.Generic;
using System.Drawing;
using System.Windows.Forms;

namespace Cikti
{
    /// <summary>Son işlerden birinin sayfalarını yeniden yazdırma (ör. kâğıt sıkışıp yarım kaldıysa).</summary>
    internal sealed class TekrarYazdirPenceresi : Form
    {
        readonly Baglam baglam;
        readonly IsKaydi kayit;
        readonly int n;
        readonly float o;
        readonly TextBox sayfalar = new TextBox();
        readonly NumericUpDown kopya = new NumericUpDown();

        public TekrarYazdirPenceresi(Baglam baglam, IsKaydi kayit)
        {
            this.baglam = baglam;
            this.kayit = kayit;
            n = kayit.Sayfalar != null ? kayit.Sayfalar.Count : 0;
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

            Etiket(kayit.Ad, Tema.Yari(11f), Tema.YaziRengi, 20, 16, 340);
            string bilgi = n + " sayfa";
            if (kayit.Kopya > 1) bilgi += " × " + kayit.Kopya + " kopya";
            if (kayit.Yarim) bilgi += " · yarım kaldı (" + kayit.Basilan + "/" + kayit.Sayfa + " basıldı)";
            Etiket(bilgi, Tema.Yazi(9f), kayit.Yarim ? Tema.Hata : Tema.Soluk, 20, 44, 340);

            Etiket("Sayfalar", Tema.Yazi(9.5f), Tema.YaziRengi, 20, 82, 80);
            sayfalar.Font = Tema.Yazi(10.5f);
            sayfalar.Text = kayit.Yarim ? SayfaAraligi.Kalan(kayit.Basilan, n) : (n == 1 ? "1" : "1-" + n);
            sayfalar.Bounds = Kutu(104, 78, 120, 26);
            Controls.Add(sayfalar);
            Etiket("ör. 2-4, 6", Tema.Yazi(8.5f), Tema.Soluk, 232, 83, 120);

            Etiket("Kopya", Tema.Yazi(9.5f), Tema.YaziRengi, 20, 120, 80);
            kopya.Minimum = 1;
            kopya.Maximum = 20;
            kopya.Value = 1;
            kopya.Font = Tema.Yazi(10.5f);
            kopya.Bounds = Kutu(104, 116, 64, 26);
            Controls.Add(kopya);

            var yazdir = new Button { Text = "Yazdır", Font = Tema.Yari(9.5f), FlatStyle = FlatStyle.Flat, BackColor = Tema.Vurgu, ForeColor = Color.White };
            yazdir.FlatAppearance.BorderSize = 0;
            yazdir.Bounds = Kutu(160, 166, 100, 32);
            yazdir.Click += delegate { Yazdir(); };
            Controls.Add(yazdir);
            var vazgec = new Button { Text = "Vazgeç", Font = Tema.Yazi(9.5f), FlatStyle = FlatStyle.Flat, ForeColor = Tema.Vurgu };
            vazgec.FlatAppearance.BorderColor = Tema.Vurgu;
            vazgec.Bounds = Kutu(268, 166, 92, 32);
            vazgec.Click += delegate { Close(); };
            Controls.Add(vazgec);
            AcceptButton = yazdir;
            CancelButton = vazgec;

            ClientSize = new Size(P(380), P(216));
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

        void Yazdir()
        {
            List<int> secili = SayfaAraligi.Coz(sayfalar.Text, n);
            if (secili == null)
            {
                MessageBox.Show(this, "Sayfa numaralarını 1 ile " + n + " arasında yaz (ör. 2-4, 6).", Program.Ad,
                    MessageBoxButtons.OK, MessageBoxIcon.Information);
                return;
            }
            baglam.Alici.TekrarYazdir(kayit, secili, (int)kopya.Value);
            Close();
        }
    }
}

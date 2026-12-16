using System;
using System.Collections.Generic;
using System.Drawing;
using System.Drawing.Drawing2D;
using System.Windows.Forms;
using Net.Codecrete.QrCodeGenerator;

namespace Cikti
{
    /// <summary>Durum, yazıcı seçimi, telefon eşleştirme (QR) ve son işler.</summary>
    internal sealed class AnaPencere : Form
    {
        readonly Baglam baglam;
        readonly float o;

        readonly LogoKutusu logo = new LogoKutusu();
        readonly Label baslik = new Label();
        readonly Label altBaslik = new Label();

        readonly Kart durumKart = new Kart();
        readonly Nokta nokta = new Nokta();
        readonly Label durumYazi = new Label();
        readonly Label durumAlt = new Label();

        readonly Kart yaziciKart = new Kart();
        readonly Label yaziciBaslik = new Label();
        readonly ComboBox yaziciSecim = new ComboBox();

        readonly Kart arsivKart = new Kart();
        readonly Label arsivBaslik = new Label();
        readonly Label arsivYol = new Label();
        readonly LinkLabel arsivDegistir = new LinkLabel();

        readonly Kart telefonKart = new Kart();
        readonly Label telefonBaslik = new Label();
        readonly PictureBox qr = new PictureBox();
        readonly Label telefonYazi = new Label();
        readonly LinkLabel qrGoster = new LinkLabel();
        readonly LinkLabel yeniKod = new LinkLabel();
        readonly LinkLabel qrGizle = new LinkLabel();

        readonly Kart islerKart = new Kart();
        readonly Label islerBaslik = new Label();
        readonly Label islerIpucu = new Label();
        readonly ListBox isListesi = new ListBox();

        readonly Label surumYazi = new Label();
        readonly Button guncelleButon = new Button();

        bool qrAcik;
        bool yukleniyor;
        string qrMetni = "";

        public AnaPencere(Baglam baglam)
        {
            this.baglam = baglam;
            SuspendLayout();
            AutoScaleMode = AutoScaleMode.None;
            o = DeviceDpi / 96f;
            Text = Program.Ad;
            Icon = Tema.Simge;
            BackColor = Tema.Arka;
            Font = Tema.Yazi(9.5f);
            FormBorderStyle = FormBorderStyle.FixedSingle;
            MaximizeBox = false;
            StartPosition = FormStartPosition.CenterScreen;
            ShowInTaskbar = true;

            Ekle(this, logo, 20, 18, 46, 46);
            Etiket(this, baslik, Program.Ad, Tema.Yari(15f), Tema.YaziRengi, 76, 14);
            Etiket(this, altBaslik, "Telefondan gelen işleri yazıcıya gönderir", Tema.Yazi(9f), Tema.Soluk, 78, 45);

            Controls.Add(durumKart);
            Ekle(durumKart, nokta, 20, 22, 12, 12);
            Etiket(durumKart, durumYazi, "", Tema.Yari(11f), Tema.YaziRengi, 40, 13);
            Etiket(durumKart, durumAlt, "", Tema.Yazi(9f), Tema.Soluk, 41, 39);

            Controls.Add(yaziciKart);
            Etiket(yaziciKart, yaziciBaslik, "Yazıcı", Tema.Yari(10f), Tema.YaziRengi, 18, 12);
            yaziciSecim.DropDownStyle = ComboBoxStyle.DropDownList;
            yaziciSecim.Font = Tema.Yazi(10f);
            yaziciSecim.FlatStyle = FlatStyle.System;
            Ekle(yaziciKart, yaziciSecim, 18, 40, 372, 28);
            yaziciSecim.SelectedIndexChanged += delegate
            {
                if (!yukleniyor && yaziciSecim.SelectedItem != null) baglam.Ayar.Yazici = (string)yaziciSecim.SelectedItem;
            };

            Controls.Add(arsivKart);
            Etiket(arsivKart, arsivBaslik, "Taramaların kaydedildiği yer", Tema.Yari(10f), Tema.YaziRengi, 18, 12);
            Etiket(arsivKart, arsivYol, "", Tema.Yazi(9f), Tema.Soluk, 18, 38);
            arsivYol.AutoSize = false;
            arsivYol.AutoEllipsis = true;
            arsivYol.Size = new Size(P(372), P(20));
            Bag(arsivKart, arsivDegistir, "Değiştir", 0, 12);
            arsivDegistir.LinkClicked += delegate { ArsivSec(); };

            Controls.Add(telefonKart);
            Etiket(telefonKart, telefonBaslik, "", Tema.Yari(10f), Tema.YaziRengi, 18, 12);
            qr.SizeMode = PictureBoxSizeMode.CenterImage;
            qr.BackColor = Color.White;
            Ekle(telefonKart, qr, 94, 40, 220, 220);
            telefonYazi.TextAlign = ContentAlignment.TopCenter;
            Etiket(telefonKart, telefonYazi, "Telefonda: Çıktı → Yazıcı → Bilgisayarla eşleştir\nve bu kodu okut.", Tema.Yazi(9f), Tema.Soluk, 18, 266, false);
            telefonYazi.Size = new Size(P(372), P(40));
            Bag(telefonKart, qrGoster, "Eşleştirme kodunu göster", 18, 40);
            qrGoster.LinkClicked += delegate { qrAcik = true; Yenile(); };
            Bag(telefonKart, yeniKod, "Yeni kod oluştur", 0, 12);
            yeniKod.LinkClicked += delegate { YeniKod(); };
            Bag(telefonKart, qrGizle, "Gizle", 0, 12);
            qrGizle.LinkClicked += delegate { qrAcik = false; Yenile(); };

            Controls.Add(islerKart);
            Etiket(islerKart, islerBaslik, "Son işler", Tema.Yari(10f), Tema.YaziRengi, 18, 12);
            isListesi.BorderStyle = BorderStyle.None;
            isListesi.DrawMode = DrawMode.OwnerDrawFixed;
            isListesi.ItemHeight = P(24);
            isListesi.Font = Tema.Yazi(9.5f);
            isListesi.SelectionMode = SelectionMode.None;
            isListesi.BackColor = Color.White;
            isListesi.DrawItem += IsCiz;
            isListesi.MouseClick += delegate (object s, MouseEventArgs e)
            {
                var k = SatirKaydi(e.Location);
                if (k != null && k.Sayfalar != null) baglam.TekrarYazdirSor(k, this);
            };
            isListesi.MouseMove += delegate (object s, MouseEventArgs e)
            {
                var k = SatirKaydi(e.Location);
                isListesi.Cursor = k != null && k.Sayfalar != null ? Cursors.Hand : Cursors.Default;
            };
            Ekle(islerKart, isListesi, 18, 40, 372, 96);
            Etiket(islerKart, islerIpucu, "Tekrar yazdırmak için işe tıkla", Tema.Yazi(8.5f), Tema.Soluk, 0, 14);

            Etiket(this, surumYazi, "Sürüm " + Program.Surum, Tema.Yazi(8.5f), Tema.Soluk, 20, 0);
            guncelleButon.Text = "Güncellemeye bak";
            guncelleButon.Font = Tema.Yari(9.5f);
            guncelleButon.FlatStyle = FlatStyle.Flat;
            guncelleButon.FlatAppearance.BorderColor = Tema.Vurgu;
            guncelleButon.Cursor = Cursors.Hand;
            Ekle(this, guncelleButon, 0, 0, 170, 32);
            guncelleButon.Click += delegate { baglam.GuncelleDugmesi(); };

            ClientSize = new Size(P(440), P(700));
            ResumeLayout(false);

            YazicilariDoldur();
            Yenile();
        }

        int P(float v) { return (int)Math.Round(v * o); }

        void Ekle(Control ana, Control c, float x, float y, float g, float y2)
        {
            c.Bounds = new Rectangle(P(x), P(y), P(g), P(y2));
            ana.Controls.Add(c);
        }

        void Etiket(Control ana, Label l, string metin, Font f, Color renk, float x, float y, bool otomatik = true)
        {
            l.Text = metin;
            l.Font = f;
            l.ForeColor = renk;
            l.BackColor = ana is Kart ? Tema.KartRengi : Tema.Arka;
            l.AutoSize = otomatik;
            l.Location = new Point(P(x), P(y));
            ana.Controls.Add(l);
        }

        void Bag(Control ana, LinkLabel l, string metin, float x, float y)
        {
            l.Text = metin;
            l.Font = Tema.Yazi(9f);
            l.LinkColor = Tema.Vurgu;
            l.ActiveLinkColor = Tema.VurguKoyu;
            l.LinkBehavior = LinkBehavior.HoverUnderline;
            l.BackColor = Tema.KartRengi;
            l.AutoSize = true;
            l.Location = new Point(P(x), P(y));
            ana.Controls.Add(l);
        }

        void YazicilariDoldur()
        {
            yukleniyor = true;
            yaziciSecim.Items.Clear();
            List<string> liste = WindowsYazici.Liste();
            foreach (string y in liste) yaziciSecim.Items.Add(y);
            string secili = WindowsYazici.Sec(baglam.Ayar.Yazici);
            int i = liste.IndexOf(secili);
            if (i >= 0) yaziciSecim.SelectedIndex = i;
            yukleniyor = false;
            if (i >= 0 && baglam.Ayar.Yazici != secili) baglam.Ayar.Yazici = secili;
        }

        void YeniKod()
        {
            if (baglam.Ayar.Eslesti &&
                MessageBox.Show(this, "Yeni kod oluşturulursa telefonun yeniden eşleştirilmesi gerekir. Devam edilsin mi?",
                    Program.Ad, MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            baglam.YeniAnahtar();
            qrAcik = true;
            Yenile();
        }

        public void Yenile()
        {
            if (IsDisposed) return;
            SuspendLayout();

            // Durum
            Alici a = baglam.Alici;
            nokta.Renk = a.Bagli ? Tema.Basari : Tema.Uyari;
            durumYazi.Text = a.DurumMetni;
            IsKaydi son = baglam.Isler.Count > 0 ? baglam.Isler[0] : null;
            durumAlt.Text = son != null
                ? "Son iş: " + Alici.Saat(son.Zaman) + " · " + son.Ad + " · " + son.Sayfa + " sayfa"
                : (baglam.Ayar.Eslesti ? "Telefon eşleşti" : "Telefon henüz eşleşmedi");
            durumAlt.MaximumSize = new Size(P(360), 0);

            // Telefon kartı
            bool eslesti = baglam.Ayar.Eslesti;
            bool qrGorunsun = !eslesti || qrAcik;
            telefonBaslik.Text = eslesti ? "Telefon eşleşti  ✓" : "Telefonu eşleştir";
            telefonBaslik.ForeColor = eslesti ? Tema.Basari : Tema.YaziRengi;
            qr.Visible = qrGorunsun;
            telefonYazi.Visible = qrGorunsun;
            qrGoster.Visible = !qrGorunsun;
            yeniKod.Visible = qrGorunsun;
            qrGizle.Visible = eslesti && qrAcik; // eşleşmeden önce kod hep görünür
            if (qrGorunsun) QrCiz();

            // Yerleşim
            float y = 84;
            durumKart.Bounds = Kutu(16, y, 408, 68); y += 68 + 12;
            yaziciKart.Bounds = Kutu(16, y, 408, 84); y += 84 + 12;
            string kok = baglam.Ayar.Arsiv;
            bool kokVar = !string.IsNullOrEmpty(kok) && System.IO.Directory.Exists(kok);
            arsivYol.Text = kokVar ? kok : "Seçilmedi: telefondan taranan belgeler kaydedilemez";
            arsivYol.ForeColor = kokVar ? Tema.Soluk : Tema.Uyari;
            arsivKart.Bounds = Kutu(16, y, 408, 68); y += 68 + 12;
            arsivDegistir.Location = new Point(arsivKart.Width - arsivDegistir.Width - P(18), P(12));
            float telefonY = qrGorunsun ? 316 : 70;
            telefonKart.Bounds = Kutu(16, y, 408, telefonY); y += telefonY + 12;
            yeniKod.Location = new Point(telefonKart.Width - yeniKod.Width - P(18), P(12));
            qrGizle.Location = new Point(yeniKod.Left - qrGizle.Width - P(14), P(12));
            islerKart.Bounds = Kutu(16, y, 408, 148); y += 148 + 12;
            bool tekrarVar = false;
            foreach (IsKaydi k in baglam.Isler) if (k.Sayfalar != null) tekrarVar = true;
            islerIpucu.Visible = tekrarVar;
            islerIpucu.Location = new Point(islerKart.Width - islerIpucu.Width - P(18), P(14));
            surumYazi.Location = new Point(P(20), P(y + 8));
            guncelleButon.Location = new Point(P(424) - guncelleButon.Width, P(y));
            GuncelleDugmesiniAyarla();
            ClientSize = new Size(P(440), P(y + 44));

            // İşler
            isListesi.BeginUpdate();
            isListesi.Items.Clear();
            foreach (IsKaydi k in baglam.Isler) isListesi.Items.Add(k);
            if (baglam.Isler.Count == 0) isListesi.Items.Add("Henüz iş gelmedi");
            isListesi.EndUpdate();

            ResumeLayout(true);
            Invalidate(true);
        }

        Rectangle Kutu(float x, float y, float g, float h) { return new Rectangle(P(x), P(y), P(g), P(h)); }

        void ArsivSec()
        {
            using (var d = new FolderBrowserDialog())
            {
                d.Description = "Müşteri klasörlerinin olduğu klasörü seç (ör. OneDrive içindeki üretim klasörü).";
                d.ShowNewFolderButton = false;
                string kok = baglam.Ayar.Arsiv;
                if (!string.IsNullOrEmpty(kok) && System.IO.Directory.Exists(kok)) d.SelectedPath = kok;
                if (d.ShowDialog(this) != DialogResult.OK) return;
                baglam.Ayar.Arsiv = d.SelectedPath;
                Kayit.Yaz("Taramaların kaydedileceği yer: " + d.SelectedPath);
            }
            Yenile();
        }

        /// <summary>Düğme her zaman görünür: yeni sürüm varsa "Güncelle (x)", yoksa "Güncellemeye bak".</summary>
        void GuncelleDugmesiniAyarla()
        {
            bool yeniVar = baglam.Guncellemesi != null;
            string metin;
            if (baglam.Guncelleniyor) metin = "Güncelleniyor…";
            else if (baglam.Bakiliyor) metin = "Bakılıyor…";
            else if (yeniVar) metin = "Güncelle (" + baglam.Guncellemesi.Surum + ")";
            else if (baglam.BakmaSonucu != null) metin = baglam.BakmaSonucu;
            else metin = "Güncellemeye bak";
            guncelleButon.Text = metin;
            guncelleButon.Enabled = !baglam.Guncelleniyor && !baglam.Bakiliyor;
            guncelleButon.FlatAppearance.BorderSize = yeniVar ? 0 : 1;
            guncelleButon.BackColor = yeniVar ? Tema.Vurgu : Tema.KartRengi;
            guncelleButon.ForeColor = yeniVar ? Color.White : Tema.Vurgu;
            guncelleButon.Visible = true;
        }

        void QrCiz()
        {
            string metin = baglam.Ayar.Anahtarlar.QrMetni();
            if (metin == qrMetni && qr.Image != null) return;
            qrMetni = metin;
            QrCode kod = QrCode.EncodeText(metin, QrCode.Ecc.Medium);
            int kenar = 4;
            int n = kod.Size + 2 * kenar;
            int birim = Math.Max(1, qr.Width / n);
            var bmp = new Bitmap(n * birim, n * birim);
            using (Graphics g = Graphics.FromImage(bmp))
            {
                g.Clear(Color.White);
                using (var siyah = new SolidBrush(Color.Black))
                {
                    for (int yy = 0; yy < kod.Size; yy++)
                        for (int xx = 0; xx < kod.Size; xx++)
                            if (kod.GetModule(xx, yy)) g.FillRectangle(siyah, (xx + kenar) * birim, (yy + kenar) * birim, birim, birim);
                }
            }
            Image eski = qr.Image;
            qr.Image = bmp;
            if (eski != null) eski.Dispose();
        }

        IsKaydi SatirKaydi(Point p)
        {
            int i = isListesi.IndexFromPoint(p);
            return i >= 0 && i < isListesi.Items.Count ? isListesi.Items[i] as IsKaydi : null;
        }

        void IsCiz(object sender, DrawItemEventArgs e)
        {
            if (e.Index < 0) return;
            e.Graphics.FillRectangle(Brushes.White, e.Bounds);
            object o2 = isListesi.Items[e.Index];
            var k = o2 as IsKaydi;
            TextFormatFlags b = TextFormatFlags.Left | TextFormatFlags.VerticalCenter | TextFormatFlags.EndEllipsis | TextFormatFlags.NoPrefix;
            if (k == null)
            {
                TextRenderer.DrawText(e.Graphics, o2.ToString(), isListesi.Font, e.Bounds, Tema.Soluk, b);
                return;
            }
            var saatAlani = new Rectangle(e.Bounds.X, e.Bounds.Y, P(46), e.Bounds.Height);
            TextRenderer.DrawText(e.Graphics, Alici.Saat(k.Zaman), isListesi.Font, saatAlani, Tema.Soluk, b);
            string sag;
            Color sagRenk;
            if (k.Yazdiriliyor && k.Sorun != Sorun.Yok) { sag = Sorunlar.Baslik(k.Sorun).ToLower(new System.Globalization.CultureInfo("tr-TR")); sagRenk = Tema.Uyari; }
            else if (k.Yazdiriliyor) { sag = "yazdırılıyor…"; sagRenk = Tema.Soluk; }
            else if (k.Yarim) { sag = "yarım kaldı " + k.Basilan + "/" + k.Sayfa; sagRenk = Tema.Hata; }
            else if (k.Basarili) { sag = k.Sayfa + " sayfa"; sagRenk = Tema.Basari; }
            else { sag = "yazdırılamadı"; sagRenk = Tema.Hata; }
            Size sagBoy = TextRenderer.MeasureText(sag, isListesi.Font);
            var sagAlani = new Rectangle(e.Bounds.Right - sagBoy.Width - P(4), e.Bounds.Y, sagBoy.Width + P(4), e.Bounds.Height);
            TextRenderer.DrawText(e.Graphics, sag, isListesi.Font, sagAlani, sagRenk, b);
            var adAlani = new Rectangle(saatAlani.Right, e.Bounds.Y, sagAlani.X - saatAlani.Right - P(8), e.Bounds.Height);
            TextRenderer.DrawText(e.Graphics, k.Ad, isListesi.Font, adAlani, Tema.YaziRengi, b);
        }

        protected override void OnFormClosing(FormClosingEventArgs e)
        {
            if (e.CloseReason == CloseReason.UserClosing && !baglam.Cikiliyor)
            {
                e.Cancel = true;
                Hide();
                baglam.ArkaPlandaIpucu();
                return;
            }
            base.OnFormClosing(e);
        }
    }
}

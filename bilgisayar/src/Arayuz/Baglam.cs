using System;
using System.Collections.Generic;
using System.Threading;
using System.Windows.Forms;
using CiktiAlici.Kopru;

namespace CiktiAlici
{
    /// <summary>Programın ömrü: sistem tepsisi simgesi, pencere, alıcı ve güncelleme kontrolü.</summary>
    internal sealed class Baglam : ApplicationContext
    {
        public readonly Ayarlar Ayar;
        public readonly Alici Alici;
        public readonly List<IsKaydi> Isler = new List<IsKaydi>();
        public GuncellemeBilgisi Guncellemesi { get; private set; }
        public bool Cikiliyor { get; private set; }

        readonly Control ui = new Control();
        readonly NotifyIcon tepsi = new NotifyIcon();
        readonly System.Windows.Forms.Timer guncellemeZamani = new System.Windows.Forms.Timer();
        AnaPencere pencere;
        bool ipucuGosterildi;

        public Baglam(bool arkaplan)
        {
            ui.CreateControl();
            Ayar = Ayarlar.Yukle();
            Alici = new Alici(
                new Ntfy("CiktiAlici/" + Program.Surum),
                delegate { return Ayar.Anahtarlar; },
                delegate { return new WindowsYazici(WindowsYazici.Sec(Ayar.Yazici)); },
                delegate { return Ayar.SonMesaj; },
                Ayar.SonMesajYaz,
                Environment.MachineName,
                Program.Surum);
            Alici.DurumDegisti += delegate { Ui(Yenile); };
            Alici.TelefonGoruldu += delegate
            {
                if (Ayar.Eslesti) return;
                Ayar.Eslesti = true;
                Ui(Yenile);
            };
            Alici.IsBitti += delegate (IsKaydi k) { Ui(delegate { IsEkle(k); }); };

            var menu = new ContextMenuStrip();
            menu.Items.Add("Aç", null, delegate { Goster(); });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("Çıkış", null, delegate { Cik(false); });
            tepsi.Icon = Tema.Simge;
            tepsi.Text = "Çıktı Alıcı";
            tepsi.ContextMenuStrip = menu;
            tepsi.MouseClick += delegate (object s, MouseEventArgs e) { if (e.Button == MouseButtons.Left) Goster(); };
            tepsi.BalloonTipClicked += delegate { Goster(); };
            tepsi.Visible = true;

            Ipc.Dinle(delegate (string k) { Ui(delegate { if (k == "cik") Cik(true); else Goster(); }); });
            Alici.Baslat();
            Kayit.Yaz("Başladı: " + Program.Surum + (arkaplan ? " (arka plan)" : ""));

            if (!arkaplan || !Ayar.Eslesti) Goster();

            guncellemeZamani.Interval = 15 * 1000;
            guncellemeZamani.Tick += delegate
            {
                guncellemeZamani.Interval = 6 * 60 * 60 * 1000;
                GuncellemeKontrol();
            };
            guncellemeZamani.Start();
        }

        void Ui(Action a)
        {
            if (Cikiliyor) return;
            try
            {
                if (ui.InvokeRequired) ui.BeginInvoke(a);
                else a();
            }
            catch (ObjectDisposedException) { }
            catch (InvalidOperationException) { }
        }

        void Yenile()
        {
            if (pencere != null && !pencere.IsDisposed) pencere.Yenile();
            tepsi.Text = Alici.Bagli ? "Çıktı Alıcı · hazır" : "Çıktı Alıcı · bağlanıyor";
        }

        void IsEkle(IsKaydi k)
        {
            Isler.Insert(0, k);
            if (Isler.Count > 20) Isler.RemoveAt(Isler.Count - 1);
            Yenile();
            tepsi.ShowBalloonTip(5000, "Çıktı",
                k.Basarili ? k.Ad + " · " + k.Sayfa + " sayfa yazdırıldı" : "Yazdırılamadı: " + k.Ad + " (" + k.Durum + ")",
                k.Basarili ? ToolTipIcon.Info : ToolTipIcon.Warning);
        }

        public void Goster()
        {
            if (pencere == null || pencere.IsDisposed) pencere = new AnaPencere(this);
            else pencere.Yenile();
            pencere.Show();
            if (pencere.WindowState == FormWindowState.Minimized) pencere.WindowState = FormWindowState.Normal;
            pencere.Activate();
        }

        public void ArkaPlandaIpucu()
        {
            if (ipucuGosterildi) return;
            ipucuGosterildi = true;
            tepsi.ShowBalloonTip(5000, "Çıktı Alıcı arka planda çalışıyor", "Telefondan gelen işler yazdırılmaya devam edecek.", ToolTipIcon.Info);
        }

        public void YeniAnahtar()
        {
            Ayar.YeniAnahtar();
            Alici.YenidenBaglan();
            Kayit.Yaz("Yeni eşleştirme kodu oluşturuldu.");
        }

        void GuncellemeKontrol()
        {
            ThreadPool.QueueUserWorkItem(delegate
            {
                GuncellemeBilgisi b = Guncelleme.Kontrol();
                if (b == null) return;
                Ui(delegate
                {
                    bool yeni = Guncellemesi == null || Guncellemesi.Surum != b.Surum;
                    Guncellemesi = b;
                    Yenile();
                    if (yeni) tepsi.ShowBalloonTip(5000, "Çıktı Alıcı", "Yeni sürüm " + b.Surum + " hazır. Güncellemek için tıkla.", ToolTipIcon.Info);
                });
            });
        }

        public void Guncelle()
        {
            GuncellemeBilgisi b = Guncellemesi;
            if (b == null) return;
            if (pencere != null) pencere.UseWaitCursor = true;
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    Guncelleme.IndirVeBaslat(b);
                    Ui(delegate { Cik(true); });
                }
                catch (Exception ex)
                {
                    Kayit.Yaz("Güncellenemedi: " + ex.Message);
                    Ui(delegate
                    {
                        if (pencere != null) pencere.UseWaitCursor = false;
                        MessageBox.Show(pencere, "Güncelleme indirilemedi:\n\n" + ex.Message, "Çıktı Alıcı", MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    });
                }
            });
        }

        public void Cik(bool sessiz)
        {
            if (Cikiliyor) return;
            if (!sessiz && MessageBox.Show(pencere != null && pencere.Visible ? pencere : null,
                    "Çıktı Alıcı kapanırsa telefondan gönderilen işler yazdırılmaz. Kapatılsın mı?",
                    "Çıktı Alıcı", MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            Cikiliyor = true;
            Kayit.Yaz("Kapatıldı.");
            Alici.Durdur();
            guncellemeZamani.Stop();
            tepsi.Visible = false;
            tepsi.Dispose();
            if (pencere != null && !pencere.IsDisposed) pencere.Close();
            ExitThread();
        }
    }
}

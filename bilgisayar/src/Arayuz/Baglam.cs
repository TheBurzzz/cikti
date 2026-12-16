using System;
using System.Collections.Generic;
using System.Threading;
using System.Windows.Forms;
using Cikti.Kopru;

namespace Cikti
{
    /// <summary>
    /// Programın ömrü: sistem tepsisi simgesi, pencere, alıcı ve güncelleme kontrolü.
    /// Yeni sürüm çıkınca, o sırada iş yoksa kendiliğinden güncellenir.
    /// </summary>
    internal sealed class Baglam : ApplicationContext
    {
        public readonly Ayarlar Ayar;
        public readonly Alici Alici;
        public readonly List<IsKaydi> Isler = new List<IsKaydi>();
        public GuncellemeBilgisi Guncellemesi { get; private set; }
        public bool Cikiliyor { get; private set; }

        /// <summary>Penceredeki güncelleme düğmesi için: elle bakılıyor mu, güncelleniyor mu, son bakmanın sonucu.</summary>
        public bool Bakiliyor { get; private set; }
        public bool Guncelleniyor { get { return guncelleniyor; } }
        public string BakmaSonucu { get; private set; }

        readonly Control ui = new Control();
        readonly NotifyIcon tepsi = new NotifyIcon();
        readonly System.Windows.Forms.Timer guncellemeZamani = new System.Windows.Forms.Timer();
        readonly System.Windows.Forms.Timer sonucZamani = new System.Windows.Forms.Timer();
        readonly System.Windows.Forms.Timer oneDriveZamani = new System.Windows.Forms.Timer();
        AnaPencere pencere;
        bool ipucuGosterildi;
        bool guncelleniyor;

        const int KontrolAraligi = 2 * 60 * 60 * 1000;

        public Baglam(bool arkaplan, bool guncellendi)
        {
            ui.CreateControl();
            Ayar = Ayarlar.Yukle();
            Alici = new Alici(
                new Ntfy("Cikti/" + Program.Surum),
                delegate { return Ayar.Anahtarlar; },
                delegate { return new WindowsYazici(WindowsYazici.Sec(Ayar.Yazici)); },
                new DiskArsiv(delegate { return Ayar.Arsiv; }),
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
            Alici.IsBitti += delegate (IsKaydi k)
            {
                Ayar.Kaydet(); // son mesaj diske yazılsın: yeniden açılınca aynı iş tekrar basılmasın
                Ui(delegate { IsEkle(k); });
            };
            Alici.IsGuncellendi += delegate (IsKaydi k) { Ui(delegate { IsGuncelle(k); }); };

            var menu = new ContextMenuStrip();
            menu.Items.Add("Aç", null, delegate { Goster(); });
            menu.Items.Add(new ToolStripSeparator());
            menu.Items.Add("Çıkış", null, delegate { Cik(false); });
            tepsi.Icon = Tema.Simge;
            tepsi.Text = Program.Ad;
            tepsi.ContextMenuStrip = menu;
            tepsi.MouseClick += delegate (object s, MouseEventArgs e) { if (e.Button == MouseButtons.Left) Goster(); };
            tepsi.BalloonTipClicked += delegate { Goster(); };
            tepsi.Visible = true;

            Ipc.Dinle(delegate (string k) { Ui(delegate { if (k == "cik") Cik(true); else Goster(); }); });
            Alici.Baslat();
            Kayit.Yaz("Başladı: " + Program.Surum + (arkaplan ? " (arka plan)" : ""));

            if (!arkaplan || !Ayar.Eslesti) Goster();
            if (guncellendi) tepsi.ShowBalloonTip(5000, Program.Ad + " güncellendi", "Sürüm " + Program.Surum, ToolTipIcon.Info);

            sonucZamani.Interval = 4000;
            sonucZamani.Tick += delegate
            {
                sonucZamani.Stop();
                BakmaSonucu = null;
                Yenile();
            };

            // Sabah Windows açılınca OneDrive kendiliğinden açılmıyorsa: taramalar yüklensin diye başlat (bir kez).
            oneDriveZamani.Interval = 60 * 1000;
            oneDriveZamani.Tick += delegate
            {
                oneDriveZamani.Stop();
                string kok = Ayar.Arsiv;
                ThreadPool.QueueUserWorkItem(delegate { OneDrive.GerekirseBaslat(kok); });
            };
            oneDriveZamani.Start();

            guncellemeZamani.Interval = 15 * 1000;
            guncellemeZamani.Tick += delegate
            {
                guncellemeZamani.Interval = KontrolAraligi;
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
            tepsi.Text = Program.Ad + (Alici.Bagli ? " · hazır" : " · bağlanıyor");
        }

        void IsEkle(IsKaydi k)
        {
            Isler.Insert(0, k);
            if (Isler.Count > 20) Isler.RemoveAt(Isler.Count - 1);
            SayfalariBirak();
            Yenile();
            if (k.Yazdiriliyor) return; // yazıcıdan çıkınca (ya da sorun olunca) söylenir
            tepsi.ShowBalloonTip(5000, "Çıktı",
                k.Basarili ? k.Ad + " · " + k.Sayfa + " sayfa yazdırıldı" : "Yazdırılamadı: " + k.Ad + " (" + k.Durum + ")",
                k.Basarili ? ToolTipIcon.Info : ToolTipIcon.Warning);
        }

        readonly Dictionary<IsKaydi, Sorun> bildirilenSorun = new Dictionary<IsKaydi, Sorun>();
        readonly HashSet<IsKaydi> bitisiBildirildi = new HashSet<IsKaydi>();

        /// <summary>İzlenen iş değişti: sorun çıkınca ya da iş bitince bildirim.</summary>
        void IsGuncelle(IsKaydi k)
        {
            Yenile();
            if (k.Yazdiriliyor)
            {
                Sorun s = k.Sorun;
                Sorun onceki;
                bildirilenSorun.TryGetValue(k, out onceki);
                if (s == onceki) return;
                bildirilenSorun[k] = s;
                if (s != Sorun.Yok)
                    tepsi.ShowBalloonTip(8000, Sorunlar.Baslik(s) + " · " + k.Ad, Sorunlar.Ipucu(s), ToolTipIcon.Warning);
                return;
            }
            bildirilenSorun.Remove(k);
            if (!bitisiBildirildi.Add(k)) return;
            if (bitisiBildirildi.Count > 50) bitisiBildirildi.Clear();
            if (k.Yarim)
                tepsi.ShowBalloonTip(8000, "Yarım kaldı · " + k.Ad,
                    k.Basilan + "/" + k.Sayfa + " sayfa basıldı. Kalanları yazdırmak için Çıktı'da işe tıkla.", ToolTipIcon.Warning);
            else
                tepsi.ShowBalloonTip(5000, "Çıktı", k.Ad + " · " + k.Sayfa + " sayfa yazdırıldı"
                    + (k.OlanSorun != Sorun.Yok ? " (arada: " + Sorunlar.Baslik(k.OlanSorun).ToLower(new System.Globalization.CultureInfo("tr-TR")) + ")" : ""),
                    ToolTipIcon.Info);
        }

        /// <summary>Tekrar yazdırmak için saklanan sayfalar: son 3 saatin işleri, en çok ~60 MB.</summary>
        void SayfalariBirak()
        {
            long toplam = 0;
            foreach (IsKaydi k in Isler)
            {
                IList<byte[]> s = k.Sayfalar;
                if (s == null) continue;
                long boy = 0;
                foreach (byte[] b in s) boy += b.Length;
                if ((DateTime.Now - k.Zaman).TotalHours > 3 || toplam + boy > 60L * 1024 * 1024) k.Sayfalar = null;
                else toplam += boy;
            }
        }

        /// <summary>Penceredeki listeden: işin sayfalarını yeniden yazdırma penceresi.</summary>
        public void TekrarYazdirSor(IsKaydi k, IWin32Window sahip)
        {
            if (k == null || k.Sayfalar == null) return;
            using (var p = new TekrarYazdirPenceresi(this, k)) p.ShowDialog(sahip);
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
            tepsi.ShowBalloonTip(5000, Program.Ad + " arka planda çalışıyor", "Telefondan gelen işler yazdırılmaya devam edecek.", ToolTipIcon.Info);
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
                    Guncellemesi = b;
                    Yenile();
                    if (!Alici.Mesgul)
                    {
                        // Pencere açıksa yeni sürüm de pencereyle açılsın; kapalıysa sessizce arka planda.
                        Guncelle(!(pencere != null && !pencere.IsDisposed && pencere.Visible));
                    }
                    else
                    {
                        // İş varken güncellenmez; bir dakika sonra yeniden bakılır.
                        guncellemeZamani.Stop();
                        guncellemeZamani.Interval = 60 * 1000;
                        guncellemeZamani.Start();
                    }
                });
            });
        }

        /// <summary>Penceredeki düğme: yeni sürüm biliniyorsa günceller, bilinmiyorsa hemen bakar ve varsa günceller.</summary>
        public void GuncelleDugmesi()
        {
            if (Guncellemesi != null)
            {
                Guncelle(false);
                return;
            }
            if (Bakiliyor || guncelleniyor) return;
            Bakiliyor = true;
            BakmaSonucu = null;
            sonucZamani.Stop();
            Yenile();
            ThreadPool.QueueUserWorkItem(delegate
            {
                string hata;
                GuncellemeBilgisi b = Guncelleme.Kontrol(out hata);
                Ui(delegate
                {
                    Bakiliyor = false;
                    if (b != null)
                    {
                        Guncellemesi = b;
                        Guncelle(false);
                        return;
                    }
                    BakmaSonucu = hata == null ? "Güncel ✓" : "Bakılamadı";
                    Yenile();
                    sonucZamani.Start();
                });
            });
        }

        /// <summary>[sessiz]: kendiliğinden güncelleme; hata olursa yalnız kayda yazılır, düğme yine görünür kalır.</summary>
        public void Guncelle(bool sessiz)
        {
            GuncellemeBilgisi b = Guncellemesi;
            if (b == null || guncelleniyor) return;
            if (!sessiz && Alici.Mesgul)
            {
                MessageBox.Show(pencere, "Şu an telefondan gelen bir iş yazdırılıyor. Bitince tekrar dene.", Program.Ad,
                    MessageBoxButtons.OK, MessageBoxIcon.Information);
                Yenile();
                return;
            }
            guncelleniyor = true;
            Yenile();
            if (pencere != null && !sessiz) pencere.UseWaitCursor = true;
            ThreadPool.QueueUserWorkItem(delegate
            {
                try
                {
                    Guncelleme.IndirVeBaslat(b, sessiz);
                    Ui(delegate { Cik(true); });
                }
                catch (Exception ex)
                {
                    Kayit.Yaz("Güncellenemedi: " + ex.Message);
                    Ui(delegate
                    {
                        guncelleniyor = false;
                        Yenile();
                        if (pencere != null) pencere.UseWaitCursor = false;
                        if (!sessiz)
                            MessageBox.Show(pencere, "Güncelleme indirilemedi:\n\n" + ex.Message, Program.Ad, MessageBoxButtons.OK, MessageBoxIcon.Warning);
                    });
                }
            });
        }

        public void Cik(bool sessiz)
        {
            if (Cikiliyor) return;
            if (!sessiz && MessageBox.Show(pencere != null && pencere.Visible ? pencere : null,
                    Program.Ad + " kapanırsa telefondan gönderilen işler yazdırılmaz. Kapatılsın mı?",
                    Program.Ad, MessageBoxButtons.YesNo, MessageBoxIcon.Question) != DialogResult.Yes) return;
            Cikiliyor = true;
            Kayit.Yaz("Kapatıldı.");
            Alici.Durdur();
            Ayar.Kaydet();
            guncellemeZamani.Stop();
            sonucZamani.Stop();
            tepsi.Visible = false;
            tepsi.Dispose();
            if (pencere != null && !pencere.IsDisposed) pencere.Close();
            ExitThread();
        }
    }
}

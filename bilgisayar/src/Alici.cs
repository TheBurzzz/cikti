using System;
using System.Collections.Generic;
using System.Globalization;
using System.IO.Compression;
using System.IO;
using System.Text;
using System.Threading;
using Cikti.Kopru;

namespace Cikti
{
    internal interface IYazici
    {
        string Ad { get; }
        bool Var { get; }
        /// <summary>
        /// [sigdir] null ise sayfalar kâğıdın tamamını kaplar (telefonda A4'e oturtulmuş); değilse taramadır, sığdırılır.
        /// Kuyruğa gönderilen işi izlemek için bir izleyici döndürür (izlenemiyorsa null).
        /// </summary>
        IIsIzleyici Yazdir(string isAdi, IList<byte[]> sayfalar, int kopya, bool renkli, Sigdirma sigdir);
    }

    /// <summary>Taramaları kâğıda sığdırma ayarı (telefondaki yatay sayfa yönü ve kenar boşluğu).</summary>
    internal sealed class Sigdirma
    {
        public bool Sola = true;
        public float KenarMm = 5;
    }

    internal sealed class IsKaydi
    {
        public DateTime Zaman;
        public string Ad = "";
        /// <summary>Basılacak sayfa (kopyalar dahil).</summary>
        public int Sayfa;
        public bool Basarili;
        public string Durum = "";

        /// <summary>Yazıcı kuyruğunda, izleniyor.</summary>
        public volatile bool Yazdiriliyor;
        /// <summary>İş bitmeden iptal edildi (kuyruktan silindi).</summary>
        public volatile bool Yarim;
        public volatile int Basilan;
        public volatile Sorun Sorun;
        /// <summary>İş boyunca görülen en önemli sorun (bitince söylemek için).</summary>
        public volatile Sorun OlanSorun;

        /// <summary>Tekrar yazdırmak için işin sayfaları (bir süre saklanır, sonra bırakılır).</summary>
        public IList<byte[]> Sayfalar;
        public int Kopya = 1;
        public bool Renkli;
        public Sigdirma Sigdir;
    }

    /// <summary>
    /// ntfy konusunu dinler, telefondan gelen şifreli işleri yazdırır ve telefona cevap yollar.
    /// Mesaj türleri (başlıktaki "tur"): "yokla" (durum sorusu), "klasorler" (müşteri/grup klasörleri sorusu),
    /// "parca" (iş paketinin bir dilimi; ntfy ek sınırı 2 MB olduğu için iş dilimlere bölünür), "iptal".
    /// Birleşen paket "is" (telefonda A4'e oturtulmuş sayfalar: yazdır) ya da "tarama" (taranmış sayfalar:
    /// PDF yapıp müşteri\grup klasörüne kaydet ve sığdırarak yazdır) olur.
    /// </summary>
    internal sealed class Alici
    {
        public const int EnEskiIsSaniye = 180;

        public event Action DurumDegisti;
        /// <summary>İş yazıcıya gönderildi (ya da gönderilemedi): listeye eklenir.</summary>
        public event Action<IsKaydi> IsBitti;
        /// <summary>İzlenen işin durumu değişti (sorun, bitti, yarım kaldı).</summary>
        public event Action<IsKaydi> IsGuncellendi;
        public event Action TelefonGoruldu;

        public bool Bagli { get; private set; }
        public string DurumMetni { get; private set; }

        readonly Ntfy ntfy;
        readonly Func<Anahtarlar> anahtarlar;
        readonly Func<IYazici> yazici;
        readonly IArsiv arsiv;
        readonly Func<string> sonMesajOku;
        readonly Action<string> sonMesajYaz;
        readonly string bilgisayarAdi;
        readonly string surum;

        readonly object kilit = new object();
        readonly Queue<BekleyenIs> kuyruk = new Queue<BekleyenIs>();
        readonly Dictionary<string, DateTime> iptaller = new Dictionary<string, DateTime>();
        // Yalnız dinleyici iş parçacığında kullanılır.
        readonly Dictionary<string, Toplanan> toplananlar = new Dictionary<string, Toplanan>();
        long sunucuFarki;
        volatile int toplanan;
        long sonParca; // ticks
        volatile bool yazdiriliyor;
        int izlenen; // yazıcı kuyruğunda izlenen iş sayısı (Interlocked)
        volatile bool calis;
        volatile bool yenidenBaglan;
        Thread dinleyici, isci;

        sealed class BekleyenIs
        {
            public string No;
            public DateTime Zaman;
            public Paket Paket;
        }

        sealed class Toplanan
        {
            public byte[][] Dilimler;
            public int Gelen;
            public DateTime Son;
        }

        public Alici(Ntfy ntfy, Func<Anahtarlar> anahtarlar, Func<IYazici> yazici, IArsiv arsiv,
            Func<string> sonMesajOku, Action<string> sonMesajYaz, string bilgisayarAdi, string surum)
        {
            this.ntfy = ntfy;
            this.anahtarlar = anahtarlar;
            this.yazici = yazici;
            this.arsiv = arsiv;
            this.sonMesajOku = sonMesajOku;
            this.sonMesajYaz = sonMesajYaz;
            this.bilgisayarAdi = bilgisayarAdi;
            this.surum = surum;
            DurumMetni = "Başlıyor…";
        }

        public void Baslat()
        {
            if (calis) return;
            calis = true;
            dinleyici = new Thread(DinleDongusu) { IsBackground = true, Name = "Dinleyici" };
            isci = new Thread(IsciDongusu) { IsBackground = true, Name = "Yazdirici" };
            dinleyici.Start();
            isci.Start();
        }

        public void Durdur()
        {
            calis = false;
            ntfy.Durdur();
            lock (kilit) Monitor.PulseAll(kilit);
        }

        /// <summary>Eşleştirme anahtarı değişti: dinlemeyi yeni konuyla yeniden başlat.</summary>
        public void YenidenBaglan()
        {
            yenidenBaglan = true;
            ntfy.Durdur();
        }

        void Durum(bool bagli, string metin)
        {
            Bagli = bagli;
            DurumMetni = metin;
            Action d = DurumDegisti;
            if (d != null) try { d(); } catch { }
        }

        void DinleDongusu()
        {
            int bekleme = 3;
            while (calis)
            {
                yenidenBaglan = false;
                Anahtarlar a = anahtarlar();
                try
                {
                    Durum(false, "Bağlanıyor…");
                    string since = sonMesajOku();
                    if (string.IsNullOrEmpty(since)) since = (EnEskiIsSaniye / 60) + "m";
                    ntfy.Dinle(a.Konu, since, delegate (Dictionary<string, object> m) { MesajGeldi(a, m); }, delegate
                    {
                        bekleme = 3;
                        Durum(true, "Hazır, telefondan iş bekleniyor");
                    });
                }
                catch (Exception ex)
                {
                    if (!calis) break;
                    if (!yenidenBaglan)
                    {
                        Kayit.Yaz("Bağlantı koptu: " + ex.Message);
                        Durum(false, "İnternete bağlanılamadı, tekrar deneniyor");
                    }
                }
                if (!calis) break;
                if (yenidenBaglan) continue;
                for (int i = 0; i < bekleme * 10 && calis && !yenidenBaglan; i++) Thread.Sleep(100);
                bekleme = Math.Min(bekleme * 2, 60);
            }
            Durum(false, "Durdu");
        }

        void MesajGeldi(Anahtarlar a, Dictionary<string, object> m)
        {
            string olay = Json.Metin(m, "event");
            long zaman = Json.Sayi(m, "time");
            if (olay == "open" || olay == "keepalive")
            {
                // Sunucunun saati: bilgisayarın saati yanlış olsa da işlerin yaşı doğru hesaplansın.
                if (zaman > 0) sunucuFarki = zaman - SimdiSaniye();
                return;
            }
            if (olay != "message") return;
            string id = Json.Metin(m, "id");
            if (!string.IsNullOrEmpty(id)) sonMesajYaz(id);

            byte[] zarf;
            try
            {
                Dictionary<string, object> ek = Json.AltNesne(m, "attachment");
                if (ek != null)
                {
                    string url = Json.Metin(ek, "url");
                    if (string.IsNullOrEmpty(url)) return;
                    if (YasSaniye(zaman) > EnEskiIsSaniye) return; // ek zaten eski; indirmeye gerek yok
                    zarf = ntfy.Indir(url);
                }
                else
                {
                    string metin = Json.Metin(m, "message");
                    if (string.IsNullOrEmpty(metin)) return;
                    zarf = Convert.FromBase64String(metin.Trim());
                }
            }
            catch (FormatException) { return; }
            catch (Exception ex)
            {
                Kayit.Yaz("Ek indirilemedi: " + ex.Message);
                return;
            }

            Paket p;
            try { p = Paket.Oku(Zarf.Ac(a, zarf)); }
            catch (Exception ex)
            {
                Kayit.Yaz("Mesaj açılamadı: " + ex.Message);
                return;
            }

            Action g = TelefonGoruldu;
            if (g != null) try { g(); } catch { }

            string tur = Json.Metin(p.Baslik, "tur");
            string no = Json.Metin(p.Baslik, "no") ?? "";
            double yas = YasSaniye(zaman);

            if (tur == "yokla")
            {
                if (yas <= 60) Cevapla(a, no, "hazir", "", 0);
                return;
            }
            if (tur == "klasorler")
            {
                if (yas <= 60) KlasorleriGonder(a, no);
                return;
            }
            if (tur == "iptal")
            {
                lock (kilit) iptaller[no] = DateTime.UtcNow;
                return;
            }
            if (tur == "parca")
            {
                p = ParcaEkle(no, p);
                if (p == null) return; // eksik dilim var
                tur = Json.Metin(p.Baslik, "tur");
                if (Json.Metin(p.Baslik, "no") != no)
                {
                    Kayit.Yaz("Dilimler birleşmedi: " + no);
                    return;
                }
            }
            if (tur != "is" && tur != "tarama") return;
            if (yas > EnEskiIsSaniye)
            {
                Kayit.Yaz("Eski iş yazdırılmadı (" + (int)yas + " sn): " + Json.Metin(p.Baslik, "ad"));
                if (yas < 1800) Cevapla(a, no, "eski", "İş bilgisayara geç ulaştı, yazdırılmadı.", 0);
                return;
            }
            lock (kilit)
            {
                // Telefon cevap alamayıp iptal ettiyse, iptal mesajı hemen arkadan gelir: kısa bir süre bekle.
                kuyruk.Enqueue(new BekleyenIs { No = no, Zaman = DateTime.UtcNow.AddSeconds(1.5), Paket = p });
                Monitor.PulseAll(kilit);
            }
        }

        /// <summary>Dilimi saklar; hepsi geldiyse birleştirilmiş iş paketini, yoksa null döndürür.</summary>
        Paket ParcaEkle(string no, Paket p)
        {
            int sira = (int)Json.Sayi(p.Baslik, "sira", -1);
            int toplam = (int)Json.Sayi(p.Baslik, "toplam", 0);
            if (toplam < 1 || toplam > 20 || sira < 0 || sira >= toplam || p.Parcalar.Count != 1) return null;

            var eskiler = new List<string>();
            foreach (var kv in toplananlar) if ((DateTime.UtcNow - kv.Value.Son).TotalMinutes > 10) eskiler.Add(kv.Key);
            foreach (string k in eskiler) toplananlar.Remove(k);
            toplanan = toplananlar.Count;

            Interlocked.Exchange(ref sonParca, DateTime.UtcNow.Ticks);
            Toplanan t;
            if (!toplananlar.TryGetValue(no, out t) || t.Dilimler.Length != toplam)
            {
                t = new Toplanan { Dilimler = new byte[toplam][] };
                toplananlar[no] = t;
            }
            t.Son = DateTime.UtcNow;
            if (t.Dilimler[sira] == null)
            {
                t.Dilimler[sira] = p.Parcalar[0];
                t.Gelen++;
            }
            toplanan = toplananlar.Count;
            if (t.Gelen < toplam) return null;
            toplananlar.Remove(no);
            toplanan = toplananlar.Count;

            int uzunluk = 0;
            foreach (byte[] d in t.Dilimler) uzunluk += d.Length;
            var hepsi = new byte[uzunluk];
            int i = 0;
            foreach (byte[] d in t.Dilimler)
            {
                Buffer.BlockCopy(d, 0, hepsi, i, d.Length);
                i += d.Length;
            }
            try { return Paket.Oku(hepsi); }
            catch (Exception ex)
            {
                Kayit.Yaz("İş paketi okunamadı: " + ex.Message);
                return null;
            }
        }

        static long SimdiSaniye()
        {
            return (long)(DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalSeconds;
        }

        /// <summary>Mesajın yaşı, sunucunun saatine göre (bilgisayarın saati kaymış olabilir).</summary>
        double YasSaniye(long ntfyZamani)
        {
            if (ntfyZamani <= 0) return 0;
            return Math.Max(0, SimdiSaniye() + sunucuFarki - ntfyZamani);
        }

        void IsciDongusu()
        {
            while (calis)
            {
                BekleyenIs b = null;
                lock (kilit)
                {
                    while (calis && kuyruk.Count == 0) Monitor.Wait(kilit);
                    if (!calis) return;
                    b = kuyruk.Peek();
                    TimeSpan kalan = b.Zaman - DateTime.UtcNow;
                    if (kalan > TimeSpan.Zero)
                    {
                        Monitor.Wait(kilit, kalan);
                        continue;
                    }
                    kuyruk.Dequeue();
                    yazdiriliyor = true;
                    if (iptaller.ContainsKey(b.No))
                    {
                        iptaller.Remove(b.No);
                        Kayit.Yaz("İptal edilen iş atlandı: " + Json.Metin(b.Paket.Baslik, "ad"));
                        yazdiriliyor = false;
                        continue;
                    }
                    var eskiler = new List<string>();
                    foreach (var kv in iptaller) if ((DateTime.UtcNow - kv.Value).TotalMinutes > 30) eskiler.Add(kv.Key);
                    foreach (string k in eskiler) iptaller.Remove(k);
                }
                try
                {
                    if (Json.Metin(b.Paket.Baslik, "tur") == "tarama") Tarama(b);
                    else Yazdir(b);
                }
                finally { yazdiriliyor = false; }
            }
        }

        /// <summary>Kuyrukta, yazdırılmakta ya da parçaları gelmekte olan bir iş varsa true (o sırada güncellenmez).</summary>
        public bool Mesgul
        {
            get
            {
                bool parcaGeliyor = toplanan > 0 && (DateTime.UtcNow.Ticks - Interlocked.Read(ref sonParca)) < TimeSpan.TicksPerMinute * 10;
                lock (kilit) return kuyruk.Count > 0 || yazdiriliyor || parcaGeliyor || Volatile.Read(ref izlenen) > 0;
            }
        }

        /// <summary>
        /// Telefonda A4'e oturtulmuş sayfaları yazdırır. Telefon "izle" dediyse (2.0'dan beri) iş yazıcı kuyruğundan çıkana
        /// kadar izlenir: sürerse "basiliyor", sorun çıkınca "sorun", düzelince "devam", sonunda "yazdirildi" ya da "yarim"
        /// gönderilir. Eski telefonlara kuyruğa gönderince hemen "yazdirildi" denir.
        /// </summary>
        void Yazdir(BekleyenIs b)
        {
            Anahtarlar a = anahtarlar();
            string ad = Json.Metin(b.Paket.Baslik, "ad") ?? "Çıktı";
            int kopya = (int)Math.Max(1, Math.Min(20, Json.Sayi(b.Paket.Baslik, "kopya", 1)));
            bool renkli = Json.Mantik(b.Paket.Baslik, "renkli");
            bool izle = Json.Mantik(b.Paket.Baslik, "izle");
            var kayit = new IsKaydi
            {
                Zaman = DateTime.Now, Ad = ad, Sayfa = b.Paket.Parcalar.Count * kopya,
                Sayfalar = b.Paket.Parcalar, Kopya = kopya, Renkli = renkli,
            };
            IIsIzleyici iz = null;
            try
            {
                if (b.Paket.Parcalar.Count == 0) throw new Exception("işte sayfa yok");
                IYazici y = yazici();
                if (y == null || !y.Var) throw new Exception("bilgisayarda seçili yazıcı bulunamadı");
                iz = y.Yazdir(ad, b.Paket.Parcalar, kopya, renkli, null);
                kayit.Basarili = true;
                kayit.Yazdiriliyor = iz != null;
                kayit.Durum = iz != null ? "yazdırılıyor" : "yazdırıldı";
                Kayit.Yaz("Yazıcıya gönderildi: " + ad + " (" + kayit.Sayfa + " sayfa, " + y.Ad + ")");
                // İzlenen işte "basiliyor" izlemeden gider (iş hemen biterse hiç gitmez: ntfy'nin günlük mesaj sınırı).
                if (!izle || iz == null) Cevapla(a, b.No, "yazdirildi", "", kayit.Sayfa);
            }
            catch (Exception ex)
            {
                kayit.Basarili = false;
                kayit.Sayfalar = null;
                kayit.Durum = "hata: " + ex.Message;
                Kayit.Yaz("Yazdırılamadı: " + ad + ": " + ex);
                Cevapla(a, b.No, "hata", ex.Message, 0);
            }
            Action<IsKaydi> o = IsBitti;
            if (o != null) try { o(kayit); } catch { }
            if (kayit.Yazdiriliyor) IzlemeyiBaslat(kayit, iz, izle ? a : null, b.No);
        }

        /// <summary>Bu kadar sürede bitmeyen izlenen iş için telefona "basiliyor" denir.</summary>
        static readonly TimeSpan BasiliyorGecikmesi = TimeSpan.FromSeconds(4);

        /// <summary>
        /// Kuyruktaki işi arka planda izler (iş kuyruğu beklemesin: sıradaki işler bu arada yazdırılır).
        /// [telefon] null değilse durum değişiklikleri telefona da gönderilir.
        /// </summary>
        void IzlemeyiBaslat(IsKaydi k, IIsIzleyici iz, Anahtarlar telefon, string no)
        {
            Interlocked.Increment(ref izlenen);
            var t = new Thread(delegate ()
            {
                bool bitti = false;
                try
                {
                    var takip = new IsTakibi(k.Sayfa, DateTime.UtcNow);
                    DateTime basla = DateTime.UtcNow;
                    DateTime son = basla.AddMinutes(60);
                    bool haberVerildi = telefon == null;
                    while (calis && DateTime.UtcNow < son)
                    {
                        IsDurumu d;
                        try { d = iz.Oku(); }
                        catch (Exception ex)
                        {
                            Kayit.Yaz("İş izlenemedi (" + k.Ad + "): " + ex.Message);
                            break;
                        }
                        if (takip.Isle(d, DateTime.UtcNow))
                        {
                            k.Basilan = takip.Basilan;
                            k.OlanSorun = takip.OlanSorun;
                            if (takip.Bitti)
                            {
                                bitti = true;
                                break;
                            }
                            k.Sorun = takip.SuAnkiSorun;
                            k.Durum = k.Sorun != Sorun.Yok ? Sorunlar.Baslik(k.Sorun) : "yazdırılıyor";
                            Kayit.Yaz("Yazdırma: " + k.Ad + ": " + (k.Sorun != Sorun.Yok ? Sorunlar.Baslik(k.Sorun) : "sürüyor"));
                            Guncellendi(k);
                            if (telefon != null)
                            {
                                var ek = new Dictionary<string, object>
                                {
                                    { "sorun", Sorunlar.Kod(k.Sorun) }, { "basilan", takip.Basilan }, { "toplam", takip.Toplam },
                                };
                                Cevapla(telefon, no, k.Sorun != Sorun.Yok ? "sorun" : "devam", Sorunlar.Baslik(k.Sorun), k.Sayfa, ek, null);
                                haberVerildi = true;
                            }
                        }
                        if (!haberVerildi && DateTime.UtcNow - basla >= BasiliyorGecikmesi)
                        {
                            Cevapla(telefon, no, "basiliyor", "", k.Sayfa);
                            haberVerildi = true;
                        }
                        Thread.Sleep(1500);
                    }
                    k.Sorun = Sorun.Yok;
                    k.Yarim = bitti && takip.Yarim;
                    k.Basilan = takip.Basilan;
                    if (k.Yarim) k.Basarili = false;
                    k.Durum = k.Yarim ? "yarım kaldı" : "yazdırıldı";
                    Kayit.Yaz("Yazdırma bitti: " + k.Ad + ": " + (bitti ? (k.Yarim ? "yarım kaldı (" + k.Basilan + "/" + k.Sayfa + ")" : "tamam") : "izleme bırakıldı")
                        + (k.OlanSorun != Sorun.Yok ? ", arada: " + Sorunlar.Baslik(k.OlanSorun) : ""));
                    if (telefon != null)
                    {
                        var ek = new Dictionary<string, object>
                        {
                            { "basilan", takip.Basilan }, { "toplam", takip.Toplam },
                            { "sorun", Sorunlar.Kod(k.OlanSorun) }, { "sorunVardi", k.OlanSorun != Sorun.Yok },
                            { "izlenemedi", !bitti },
                        };
                        Cevapla(telefon, no, k.Yarim ? "yarim" : "yazdirildi", k.Yarim ? "Yazdırma yarım kaldı." : "", k.Sayfa, ek, null);
                    }
                }
                catch (Exception ex)
                {
                    Kayit.Yaz("İzleme hatası (" + k.Ad + "): " + ex);
                }
                finally
                {
                    k.Yazdiriliyor = false;
                    Interlocked.Decrement(ref izlenen);
                    Guncellendi(k);
                }
            }) { IsBackground = true, Name = "Izleme" };
            t.Start();
        }

        void Guncellendi(IsKaydi k)
        {
            Action<IsKaydi> g = IsGuncellendi;
            if (g != null) try { g(k); } catch { }
        }

        /// <summary>
        /// Son işlerden birinin seçili sayfalarını ([sayfaNo] 1'den başlar) yeniden yazdırır (bilgisayardaki pencereden).
        /// Telefona bir şey gönderilmez; iş yine izlenir.
        /// </summary>
        public void TekrarYazdir(IsKaydi eski, IList<int> sayfaNo, int kopya)
        {
            IList<byte[]> hepsi = eski.Sayfalar;
            if (hepsi == null || sayfaNo.Count == 0) return;
            var secili = new List<byte[]>();
            foreach (int n in sayfaNo) if (n >= 1 && n <= hepsi.Count) secili.Add(hepsi[n - 1]);
            if (secili.Count == 0) return;
            kopya = Math.Max(1, Math.Min(20, kopya));
            ThreadPool.QueueUserWorkItem(delegate
            {
                var k = new IsKaydi
                {
                    Zaman = DateTime.Now, Ad = eski.Ad + " (tekrar)", Sayfa = secili.Count * kopya,
                    Sayfalar = secili, Kopya = kopya, Renkli = eski.Renkli, Sigdir = eski.Sigdir,
                };
                IIsIzleyici iz = null;
                try
                {
                    IYazici y = yazici();
                    if (y == null || !y.Var) throw new Exception("bilgisayarda seçili yazıcı bulunamadı");
                    iz = y.Yazdir(k.Ad, secili, kopya, k.Renkli, k.Sigdir);
                    k.Basarili = true;
                    k.Yazdiriliyor = iz != null;
                    k.Durum = iz != null ? "yazdırılıyor" : "yazdırıldı";
                    Kayit.Yaz("Tekrar yazdırıldı: " + k.Ad + " (" + k.Sayfa + " sayfa)");
                }
                catch (Exception ex)
                {
                    k.Basarili = false;
                    k.Sayfalar = null;
                    k.Durum = "hata: " + ex.Message;
                    Kayit.Yaz("Tekrar yazdırılamadı: " + k.Ad + ": " + ex);
                }
                Action<IsKaydi> o = IsBitti;
                if (o != null) try { o(k); } catch { }
                if (k.Yazdiriliyor) IzlemeyiBaslat(k, iz, null, "");
            });
        }

        /// <summary>
        /// Müşteri klasörleri ve grupları. 1. parça: her satır "müşteri \t grup \t grup…"; 2. parça (2.0'dan beri):
        /// her satır "müşteri \t grup \t PDF sayısı \t yyyy-MM-dd". İkisi de UTF-8, gzip.
        /// </summary>
        void KlasorleriGonder(Anahtarlar a, string no)
        {
            var sb = new StringBuilder();
            var ay = new StringBuilder();
            string kok = null;
            try
            {
                kok = arsiv != null ? arsiv.Kok : null;
                if (kok != null)
                {
                    foreach (var m in arsiv.Klasorler())
                    {
                        sb.Append(m.Key);
                        foreach (string g in m.Value) sb.Append('\t').Append(g);
                        sb.Append('\n');
                    }
                    foreach (GrupAyrintisi g in arsiv.Ayrintilar())
                    {
                        ay.Append(g.Musteri).Append('\t').Append(g.Grup).Append('\t').Append(g.Pdf).Append('\t')
                            .Append(g.Son.HasValue ? g.Son.Value.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture) : "").Append('\n');
                    }
                }
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Klasör listesi hazırlanamadı: " + ex.Message);
            }
            var ek = new Dictionary<string, object> { { "kok", kok != null ? Path.GetFileName(kok.TrimEnd('\\')) : "" } };
            Cevapla(a, no, kok != null ? "klasorler" : "hata", kok != null ? "" : "Bilgisayarda taramaların kaydedileceği klasör seçili değil.",
                0, ek, new List<byte[]> { Sikistir(sb.ToString()), Sikistir(ay.ToString()) });
        }

        static byte[] Sikistir(string metin)
        {
            var bellek = new MemoryStream();
            using (var gz = new GZipStream(bellek, CompressionLevel.Optimal, true))
            {
                byte[] b = Encoding.UTF8.GetBytes(metin);
                gz.Write(b, 0, b.Length);
            }
            return bellek.ToArray();
        }

        /// <summary>Tarama: PDF'i müşteri\grup klasörüne kaydet, istendiyse sığdırarak yazdır.</summary>
        void Tarama(BekleyenIs b)
        {
            Anahtarlar a = anahtarlar();
            Dictionary<string, object> h = b.Paket.Baslik;
            string musteri = Json.Metin(h, "musteri") ?? "", grup = Json.Metin(h, "grup") ?? "", ad = Json.Metin(h, "ad") ?? "Tarama";
            int kopya = (int)Math.Max(1, Math.Min(20, Json.Sayi(h, "kopya", 1)));
            bool renkli = Json.Mantik(h, "renkli");
            bool yazdir = Json.Mantik(h, "yazdir");
            var sigdir = new Sigdirma { Sola = Json.Metin(h, "yon") != "saga", KenarMm = Math.Max(0, Math.Min(25, Json.Sayi(h, "kenar", 5))) };
            var kayit = new IsKaydi
            {
                Zaman = DateTime.Now, Ad = ad, Sayfa = yazdir ? b.Paket.Parcalar.Count * kopya : 0,
                Sayfalar = yazdir ? b.Paket.Parcalar : null, Kopya = kopya, Renkli = renkli, Sigdir = sigdir,
            };
            IIsIzleyici iz = null;

            string yol = null, kayitHata = null, yazdirmaHata = null;
            try
            {
                if (b.Paket.Parcalar.Count == 0) throw new Exception("taramada sayfa yok");
                if (arsiv == null) throw new Exception("kaydedilecek yer yok");
                yol = arsiv.Kaydet(musteri, grup, ad, Pdf.Jpeglerden(b.Paket.Parcalar));
                Kayit.Yaz("Kaydedildi: " + yol);
            }
            catch (Exception ex)
            {
                kayitHata = ex.Message;
                Kayit.Yaz("Tarama kaydedilemedi: " + musteri + "/" + grup + "/" + ad + ": " + ex);
            }
            if (yazdir)
            {
                try
                {
                    IYazici y = yazici();
                    if (y == null || !y.Var) throw new Exception("bilgisayarda seçili yazıcı bulunamadı");
                    iz = y.Yazdir(ad, b.Paket.Parcalar, kopya, renkli, sigdir);
                    Kayit.Yaz("Tarama yazıcıya gönderildi: " + ad + " (" + kayit.Sayfa + " sayfa, " + y.Ad + ")");
                }
                catch (Exception ex)
                {
                    yazdirmaHata = ex.Message;
                    Kayit.Yaz("Tarama yazdırılamadı: " + ad + ": " + ex);
                }
            }

            kayit.Basarili = kayitHata == null && yazdirmaHata == null;
            kayit.Yazdiriliyor = yazdir && yazdirmaHata == null && iz != null;
            if (yazdirmaHata != null) kayit.Sayfalar = null;
            kayit.Durum = kayit.Basarili
                ? (yazdir ? (kayit.Yazdiriliyor ? "kaydedildi, yazdırılıyor" : "kaydedildi, yazdırıldı") : "kaydedildi")
                : "hata: " + (kayitHata ?? yazdirmaHata);
            var ek = new Dictionary<string, object>
            {
                { "kayit", yol ?? "" },
                { "kayitHata", kayitHata ?? "" },
                { "yazdirildi", yazdir && yazdirmaHata == null },
                { "yazdirmaHata", yazdirmaHata ?? "" },
            };
            Cevapla(a, b.No, kayit.Basarili ? "tamam" : "hata", kayitHata ?? yazdirmaHata ?? "", kayit.Sayfa, ek, null);
            Action<IsKaydi> o = IsBitti;
            if (o != null) try { o(kayit); } catch { }
            // Taramanın yazdırılması bilgisayarda izlenir (telefon sıradaki modeli yüklemeye geçer).
            if (kayit.Yazdiriliyor) IzlemeyiBaslat(kayit, iz, null, b.No);
        }

        void Cevapla(Anahtarlar a, string no, string durum, string mesaj, int sayfa)
        {
            Cevapla(a, no, durum, mesaj, sayfa, null, null);
        }

        /// <summary>Cevap küçükse metin, büyükse (ntfy'nin 4 KB mesaj sınırı) şifreli ek olarak gider.</summary>
        void Cevapla(Anahtarlar a, string no, string durum, string mesaj, int sayfa, Dictionary<string, object> ek, List<byte[]> parcalar)
        {
            try
            {
                IYazici y = yazici();
                var baslik = new Dictionary<string, object>
                {
                    { "tur", "cevap" },
                    { "no", no },
                    { "durum", durum },
                    { "mesaj", mesaj ?? "" },
                    { "sayfa", sayfa },
                    { "yazici", y != null ? y.Ad : "" },
                    { "yaziciVar", y != null && y.Var },
                    { "bilgisayar", bilgisayarAdi },
                    { "surum", surum },
                    { "zaman", (long)(DateTime.UtcNow - new DateTime(1970, 1, 1, 0, 0, 0, DateTimeKind.Utc)).TotalMilliseconds },
                };
                if (ek != null) foreach (var kv in ek) baslik[kv.Key] = kv.Value;
                byte[] zarf = Zarf.Kapat(a, new Paket(baslik, parcalar).Yaz());
                string metin = Convert.ToBase64String(zarf);
                if (metin.Length <= 3800) ntfy.MetinGonder(a.YanitKonusu, metin);
                else ntfy.DosyaGonder(a.YanitKonusu, zarf, "cevap.ck");
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Cevap gönderilemedi: " + ex.Message);
            }
        }

        public static string Saat(DateTime t) { return t.ToString("HH:mm", CultureInfo.InvariantCulture); }
    }
}

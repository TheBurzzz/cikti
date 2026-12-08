using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;
using System.Threading;
using Cikti.Kopru;

namespace Cikti
{
    internal interface IYazici
    {
        string Ad { get; }
        bool Var { get; }
        void Yazdir(string isAdi, IList<byte[]> sayfalar, int kopya, bool renkli);
    }

    internal sealed class IsKaydi
    {
        public DateTime Zaman;
        public string Ad = "";
        public int Sayfa;
        public bool Basarili;
        public string Durum = "";
    }

    /// <summary>
    /// ntfy konusunu dinler, telefondan gelen şifreli işleri yazdırır ve telefona cevap yollar.
    /// Mesaj türleri (başlıktaki "tur"): "yokla" (durum sorusu), "parca" (iş paketinin bir dilimi;
    /// ntfy ek sınırı 2 MB olduğu için iş dilimlere bölünür), "is" (tek parça iş), "iptal".
    /// </summary>
    internal sealed class Alici
    {
        public const int EnEskiIsSaniye = 180;

        public event Action DurumDegisti;
        public event Action<IsKaydi> IsBitti;
        public event Action TelefonGoruldu;

        public bool Bagli { get; private set; }
        public string DurumMetni { get; private set; }

        readonly Ntfy ntfy;
        readonly Func<Anahtarlar> anahtarlar;
        readonly Func<IYazici> yazici;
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

        public Alici(Ntfy ntfy, Func<Anahtarlar> anahtarlar, Func<IYazici> yazici,
            Func<string> sonMesajOku, Action<string> sonMesajYaz, string bilgisayarAdi, string surum)
        {
            this.ntfy = ntfy;
            this.anahtarlar = anahtarlar;
            this.yazici = yazici;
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
            if (tur != "is") return;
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
                try { Yazdir(b); }
                finally { yazdiriliyor = false; }
            }
        }

        /// <summary>Kuyrukta, yazdırılmakta ya da parçaları gelmekte olan bir iş varsa true (o sırada güncellenmez).</summary>
        public bool Mesgul
        {
            get
            {
                bool parcaGeliyor = toplanan > 0 && (DateTime.UtcNow.Ticks - Interlocked.Read(ref sonParca)) < TimeSpan.TicksPerMinute * 10;
                lock (kilit) return kuyruk.Count > 0 || yazdiriliyor || parcaGeliyor;
            }
        }

        void Yazdir(BekleyenIs b)
        {
            Anahtarlar a = anahtarlar();
            string ad = Json.Metin(b.Paket.Baslik, "ad") ?? "Çıktı";
            int kopya = (int)Math.Max(1, Math.Min(20, Json.Sayi(b.Paket.Baslik, "kopya", 1)));
            bool renkli = Json.Mantik(b.Paket.Baslik, "renkli");
            var kayit = new IsKaydi { Zaman = DateTime.Now, Ad = ad, Sayfa = b.Paket.Parcalar.Count * kopya };
            try
            {
                if (b.Paket.Parcalar.Count == 0) throw new Exception("işte sayfa yok");
                IYazici y = yazici();
                if (y == null || !y.Var) throw new Exception("bilgisayarda seçili yazıcı bulunamadı");
                y.Yazdir(ad, b.Paket.Parcalar, kopya, renkli);
                kayit.Basarili = true;
                kayit.Durum = "yazdırıldı";
                Kayit.Yaz("Yazdırıldı: " + ad + " (" + kayit.Sayfa + " sayfa, " + y.Ad + ")");
                Cevapla(a, b.No, "yazdirildi", "", kayit.Sayfa);
            }
            catch (Exception ex)
            {
                kayit.Basarili = false;
                kayit.Durum = "hata: " + ex.Message;
                Kayit.Yaz("Yazdırılamadı: " + ad + ": " + ex);
                Cevapla(a, b.No, "hata", ex.Message, 0);
            }
            Action<IsKaydi> o = IsBitti;
            if (o != null) try { o(kayit); } catch { }
        }

        void Cevapla(Anahtarlar a, string no, string durum, string mesaj, int sayfa)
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
                byte[] zarf = Zarf.Kapat(a, new Paket(baslik, null).Yaz());
                ntfy.MetinGonder(a.YanitKonusu, Convert.ToBase64String(zarf));
            }
            catch (Exception ex)
            {
                Kayit.Yaz("Cevap gönderilemedi: " + ex.Message);
            }
        }

        public static string Saat(DateTime t) { return t.ToString("HH:mm", CultureInfo.InvariantCulture); }
    }
}

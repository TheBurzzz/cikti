using System;
using System.Collections.Generic;
using System.IO;
using System.Net;
using System.Text;

namespace CiktiAlici.Kopru
{
    /// <summary>
    /// ntfy.sh ile konuşur: konuyu akış olarak dinler, ek indirir, mesaj gönderir.
    /// Ücretsiz kullanımda (IP başına) günde 250 mesaj ve ek başına 2 MB sınırı vardır.
    /// </summary>
    internal sealed class Ntfy
    {
        public const string VarsayilanSunucu = "https://ntfy.sh";
        const int EnBuyukEk = 4 * 1024 * 1024;

        readonly string ajan;
        readonly string sunucu;
        readonly object kilit = new object();
        HttpWebRequest dinlenen;

        public Ntfy(string ajan, string sunucu = null)
        {
            this.ajan = ajan;
            this.sunucu = string.IsNullOrEmpty(sunucu) ? VarsayilanSunucu : sunucu.TrimEnd('/');
            try { ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12; } catch { }
        }

        HttpWebRequest Istek(string url, string yontem, int ms)
        {
            var r = (HttpWebRequest)WebRequest.Create(url);
            r.Method = yontem;
            r.UserAgent = ajan;
            r.Timeout = ms;
            r.ReadWriteTimeout = ms;
            return r;
        }

        /// <summary>Konuyu dinler; her JSON satırı için [mesaj] çağrılır. Bağlantı kopunca ya da Durdur() ile döner.</summary>
        public void Dinle(string konu, string since, Action<Dictionary<string, object>> mesaj, Action acildi)
        {
            string url = sunucu + "/" + konu + "/json" + (string.IsNullOrEmpty(since) ? "" : "?since=" + Uri.EscapeDataString(since));
            HttpWebRequest r = Istek(url, "GET", 100000);
            lock (kilit) dinlenen = r;
            try
            {
                using (var y = (HttpWebResponse)r.GetResponse())
                using (Stream s = y.GetResponseStream())
                using (var o = new StreamReader(s, Encoding.UTF8))
                {
                    if (acildi != null) acildi();
                    string satir;
                    while ((satir = o.ReadLine()) != null)
                    {
                        if (satir.Length == 0) continue;
                        Dictionary<string, object> d;
                        try { d = Json.Nesne(satir); }
                        catch (FormatException) { continue; }
                        mesaj(d);
                    }
                }
            }
            finally
            {
                lock (kilit) if (dinlenen == r) dinlenen = null;
            }
        }

        /// <summary>Süren dinlemeyi keser.</summary>
        public void Durdur()
        {
            HttpWebRequest r;
            lock (kilit) r = dinlenen;
            if (r != null) try { r.Abort(); } catch { }
        }

        public byte[] Indir(string url)
        {
            HttpWebRequest r = Istek(url, "GET", 60000);
            using (var y = (HttpWebResponse)r.GetResponse())
            using (Stream s = y.GetResponseStream())
            using (var m = new MemoryStream())
            {
                var t = new byte[65536];
                int n;
                while ((n = s.Read(t, 0, t.Length)) > 0)
                {
                    m.Write(t, 0, n);
                    if (m.Length > EnBuyukEk) throw new IOException("ek çok büyük");
                }
                return m.ToArray();
            }
        }

        public void MetinGonder(string konu, string metin)
        {
            Gonder(konu, "POST", Encoding.UTF8.GetBytes(metin), null);
        }

        public void DosyaGonder(string konu, byte[] veri, string dosyaAdi)
        {
            Gonder(konu, "PUT", veri, dosyaAdi);
        }

        void Gonder(string konu, string yontem, byte[] veri, string dosyaAdi)
        {
            HttpWebRequest r = Istek(sunucu + "/" + konu, yontem, 60000);
            if (dosyaAdi != null) r.Headers["Filename"] = dosyaAdi;
            r.ContentType = dosyaAdi != null ? "application/octet-stream" : "text/plain; charset=utf-8";
            r.ContentLength = veri.Length;
            using (Stream s = r.GetRequestStream()) s.Write(veri, 0, veri.Length);
            using (var y = (HttpWebResponse)r.GetResponse()) { }
        }

        /// <summary>Konudaki mesajları bir kez çeker (bekletmeden).</summary>
        public List<Dictionary<string, object>> Yokla(string konu, string since)
        {
            var liste = new List<Dictionary<string, object>>();
            string url = sunucu + "/" + konu + "/json?poll=1" + (string.IsNullOrEmpty(since) ? "" : "&since=" + Uri.EscapeDataString(since));
            HttpWebRequest r = Istek(url, "GET", 30000);
            using (var y = (HttpWebResponse)r.GetResponse())
            using (var o = new StreamReader(y.GetResponseStream(), Encoding.UTF8))
            {
                string satir;
                while ((satir = o.ReadLine()) != null)
                {
                    if (satir.Length == 0) continue;
                    try { liste.Add(Json.Nesne(satir)); }
                    catch (FormatException) { }
                }
            }
            return liste;
        }
    }
}

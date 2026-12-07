using System;
using System.Collections.Generic;
using System.Globalization;
using System.Text;

namespace CiktiAlici.Kopru
{
    /// <summary>Küçük JSON okuyucu/yazıcı (nesne, dizi, metin, sayı, true/false/null).
    /// Nesneler Dictionary&lt;string, object&gt;, diziler List&lt;object&gt;, sayılar double olur.</summary>
    internal static class Json
    {
        public static object Coz(string metin)
        {
            int i = 0;
            object deger = Deger(metin, ref i);
            Bosluk(metin, ref i);
            if (i != metin.Length) throw new FormatException("JSON sonunda fazla veri");
            return deger;
        }

        public static Dictionary<string, object> Nesne(string metin)
        {
            var d = Coz(metin) as Dictionary<string, object>;
            if (d == null) throw new FormatException("JSON nesnesi değil");
            return d;
        }

        static object Deger(string s, ref int i)
        {
            Bosluk(s, ref i);
            if (i >= s.Length) throw new FormatException("JSON eksik");
            char c = s[i];
            if (c == '{') return NesneOku(s, ref i);
            if (c == '[') return DiziOku(s, ref i);
            if (c == '"') return MetinOku(s, ref i);
            if (c == 't' && Sabit(s, ref i, "true")) return true;
            if (c == 'f' && Sabit(s, ref i, "false")) return false;
            if (c == 'n' && Sabit(s, ref i, "null")) return null;
            return SayiOku(s, ref i);
        }

        static Dictionary<string, object> NesneOku(string s, ref int i)
        {
            var d = new Dictionary<string, object>();
            i++;
            Bosluk(s, ref i);
            if (i < s.Length && s[i] == '}') { i++; return d; }
            while (true)
            {
                Bosluk(s, ref i);
                if (i >= s.Length || s[i] != '"') throw new FormatException("JSON anahtar bekleniyordu");
                string k = MetinOku(s, ref i);
                Bosluk(s, ref i);
                if (i >= s.Length || s[i] != ':') throw new FormatException("JSON ':' bekleniyordu");
                i++;
                d[k] = Deger(s, ref i);
                Bosluk(s, ref i);
                if (i >= s.Length) throw new FormatException("JSON eksik");
                if (s[i] == ',') { i++; continue; }
                if (s[i] == '}') { i++; return d; }
                throw new FormatException("JSON ',' ya da '}' bekleniyordu");
            }
        }

        static List<object> DiziOku(string s, ref int i)
        {
            var l = new List<object>();
            i++;
            Bosluk(s, ref i);
            if (i < s.Length && s[i] == ']') { i++; return l; }
            while (true)
            {
                l.Add(Deger(s, ref i));
                Bosluk(s, ref i);
                if (i >= s.Length) throw new FormatException("JSON eksik");
                if (s[i] == ',') { i++; continue; }
                if (s[i] == ']') { i++; return l; }
                throw new FormatException("JSON ',' ya da ']' bekleniyordu");
            }
        }

        static string MetinOku(string s, ref int i)
        {
            var sb = new StringBuilder();
            i++;
            while (i < s.Length)
            {
                char c = s[i++];
                if (c == '"') return sb.ToString();
                if (c != '\\') { sb.Append(c); continue; }
                if (i >= s.Length) break;
                char e = s[i++];
                switch (e)
                {
                    case '"': sb.Append('"'); break;
                    case '\\': sb.Append('\\'); break;
                    case '/': sb.Append('/'); break;
                    case 'b': sb.Append('\b'); break;
                    case 'f': sb.Append('\f'); break;
                    case 'n': sb.Append('\n'); break;
                    case 'r': sb.Append('\r'); break;
                    case 't': sb.Append('\t'); break;
                    case 'u':
                        if (i + 4 > s.Length) throw new FormatException("JSON \\u eksik");
                        sb.Append((char)int.Parse(s.Substring(i, 4), NumberStyles.HexNumber, CultureInfo.InvariantCulture));
                        i += 4;
                        break;
                    default: throw new FormatException("JSON kaçış hatası");
                }
            }
            throw new FormatException("JSON metni kapanmadı");
        }

        static object SayiOku(string s, ref int i)
        {
            int bas = i;
            while (i < s.Length && "+-0123456789.eE".IndexOf(s[i]) >= 0) i++;
            if (i == bas) throw new FormatException("JSON değer bekleniyordu");
            return double.Parse(s.Substring(bas, i - bas), NumberStyles.Float, CultureInfo.InvariantCulture);
        }

        static bool Sabit(string s, ref int i, string sabit)
        {
            if (string.CompareOrdinal(s, i, sabit, 0, sabit.Length) != 0) throw new FormatException("JSON değer hatası");
            i += sabit.Length;
            return true;
        }

        static void Bosluk(string s, ref int i)
        {
            while (i < s.Length && char.IsWhiteSpace(s[i])) i++;
        }

        // ---------------- Yazma ----------------

        public static string Yaz(IDictionary<string, object> d)
        {
            var sb = new StringBuilder();
            DegerYaz(sb, d);
            return sb.ToString();
        }

        static void DegerYaz(StringBuilder sb, object v)
        {
            if (v == null) { sb.Append("null"); return; }
            var s = v as string;
            if (s != null) { MetinYaz(sb, s); return; }
            if (v is bool) { sb.Append((bool)v ? "true" : "false"); return; }
            if (v is int || v is long) { sb.Append(Convert.ToInt64(v).ToString(CultureInfo.InvariantCulture)); return; }
            if (v is double) { sb.Append(((double)v).ToString("R", CultureInfo.InvariantCulture)); return; }
            var d = v as IDictionary<string, object>;
            if (d != null)
            {
                sb.Append('{');
                bool ilk = true;
                foreach (var kv in d)
                {
                    if (!ilk) sb.Append(',');
                    ilk = false;
                    MetinYaz(sb, kv.Key);
                    sb.Append(':');
                    DegerYaz(sb, kv.Value);
                }
                sb.Append('}');
                return;
            }
            throw new ArgumentException("JSON'a yazılamayan tür: " + v.GetType().Name);
        }

        static void MetinYaz(StringBuilder sb, string s)
        {
            sb.Append('"');
            foreach (char c in s)
            {
                switch (c)
                {
                    case '"': sb.Append("\\\""); break;
                    case '\\': sb.Append("\\\\"); break;
                    case '\n': sb.Append("\\n"); break;
                    case '\r': sb.Append("\\r"); break;
                    case '\t': sb.Append("\\t"); break;
                    default:
                        if (c < 0x20) sb.Append("\\u").Append(((int)c).ToString("x4", CultureInfo.InvariantCulture));
                        else sb.Append(c);
                        break;
                }
            }
            sb.Append('"');
        }

        // ---------------- Okuma yardımcıları ----------------

        public static string Metin(Dictionary<string, object> d, string k)
        {
            object v;
            return d.TryGetValue(k, out v) ? v as string : null;
        }

        public static long Sayi(Dictionary<string, object> d, string k, long varsayilan = 0)
        {
            object v;
            if (d.TryGetValue(k, out v) && v is double) return (long)(double)v;
            return varsayilan;
        }

        public static bool Mantik(Dictionary<string, object> d, string k)
        {
            object v;
            return d.TryGetValue(k, out v) && v is bool && (bool)v;
        }

        public static Dictionary<string, object> AltNesne(Dictionary<string, object> d, string k)
        {
            object v;
            return d.TryGetValue(k, out v) ? v as Dictionary<string, object> : null;
        }
    }
}

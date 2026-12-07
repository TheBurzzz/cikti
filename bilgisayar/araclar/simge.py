"""Çıktı Alıcı simgesi (simge.ico): turuncu kare içinde beyaz yazıcı. Telefondaki simgeyle aynı çizim.
Kullanım: python3 araclar/simge.py  (bilgisayar/ klasöründen)"""
from PIL import Image, ImageDraw

def ciz(boy: int) -> Image.Image:
    k = 4  # yumuşak kenar için büyük çiz, sonra küçült
    n = boy * k
    img = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    # Arka plan: dikey turuncu geçiş, yuvarlak köşe
    maske = Image.new("L", (n, n), 0)
    ImageDraw.Draw(maske).rounded_rectangle([0, 0, n - 1, n - 1], radius=int(n * 0.24), fill=255)
    gecis = Image.new("RGBA", (n, n))
    for y in range(n):
        t = y / max(1, n - 1)
        r = int(240 + (206 - 240) * t); g = int(112 + (74 - 112) * t); b = int(40 + (6 - 40) * t)
        ImageDraw.Draw(gecis).line([(0, y), (n, y)], fill=(r, g, b, 255))
    img.paste(gecis, (0, 0), maske)

    def X(v): return (v - 14) / 80 * n
    def Y(v): return (v - 14) / 80 * n

    d = ImageDraw.Draw(img)
    d.rectangle([X(40), Y(28), X(68), Y(44)], fill=(255, 224, 204, 255))
    d.rounded_rectangle([X(28), Y(40), X(80), Y(68)], radius=n * 6 / 80, fill=(255, 255, 255, 255))
    d.rectangle([X(36), Y(57), X(72), Y(61)], fill=(154, 58, 6, 255))
    d.rectangle([X(40), Y(59), X(68), Y(82)], fill=(255, 255, 255, 255))
    d.rectangle([X(44), Y(66), X(64), Y(68.5)], fill=(226, 88, 11, 255))
    d.rectangle([X(44), Y(72), X(58), Y(74.5)], fill=(226, 88, 11, 255))
    rr = n * 2.5 / 80
    d.ellipse([X(72) - rr, Y(49) - rr, X(72) + rr, Y(49) + rr], fill=(226, 88, 11, 255))
    return img.resize((boy, boy), Image.LANCZOS)

if __name__ == "__main__":
    boylar = [16, 20, 24, 32, 40, 48, 64, 128, 256]
    buyuk = ciz(256)
    buyuk.save("simge.ico", sizes=[(b, b) for b in boylar], append_images=[ciz(b) for b in boylar if b != 256])
    buyuk.save("araclar/simge-onizleme.png")
    print("simge.ico yazıldı")

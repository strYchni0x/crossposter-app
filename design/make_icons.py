"""Erzeugt alle App-Icons aus einer Zeichnung (braucht Pillow): python design/make_icons.py

Motiv: Sprechblase mit Verzweigung (ein Beitrag, mehrere Ziele). Farben wie FullTXT.
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
GREEN = (93, 239, 136)
DARK = (6, 9, 13)
K = 4  # Supersampling
N = 512

TAIL = [(160, 330), (240, 330), (160, 404)]
START, END1, END2 = (188, 229), (318, 177), (318, 281)


def motif() -> Image.Image:
    """Motiv als Maske im 512er-Raster; die Verzweigung ist wirklich ausgespart."""
    m = Image.new("L", (N * K, N * K), 0)
    d = ImageDraw.Draw(m)

    def dot(p, r, c):
        d.ellipse([(p[0] - r) * K, (p[1] - r) * K, (p[0] + r) * K, (p[1] + r) * K], fill=c)

    def line(a, b, w, c):
        d.line([a[0] * K, a[1] * K, b[0] * K, b[1] * K], fill=c, width=w * K)
        dot(a, w / 2, c)
        dot(b, w / 2, c)

    d.rounded_rectangle([106 * K, 112 * K, 406 * K, 346 * K], 56 * K, fill=255)
    d.polygon([(x * K, y * K) for x, y in TAIL], fill=255)
    for a, b in zip(TAIL, TAIL[1:] + TAIL[:1]):
        line(a, b, 16, 255)
    for end in (END1, END2):
        line(START, end, 20, 0)
    for p in (START, END1, END2):
        dot(p, 30, 0)
    return m


def foreground(size: int, scale: float) -> Image.Image:
    """Motiv auf transparentem Grund, um (256, 262) zentriert und skaliert."""
    big = N * K
    s = big * scale / N
    mask = Image.new("L", (big, big), 0)
    part = motif().resize((round(N * s), round(N * s)), Image.LANCZOS)
    mask.paste(part, (round(big / 2 - 256 * s), round(big / 2 - 262 * s)))
    img = Image.new("RGBA", (size, size), GREEN + (0,))
    img.putalpha(mask.resize((size, size), Image.LANCZOS))
    return img


def full(size: int) -> Image.Image:
    bg = Image.new("RGBA", (N * K, N * K), (0, 0, 0, 0))
    ImageDraw.Draw(bg).rounded_rectangle([0, 0, N * K - 1, N * K - 1], 92 * K, fill=DARK + (255,))
    bg.alpha_composite(foreground(N * K, 1.0))
    return bg.resize((size, size), Image.LANCZOS)


def save(img: Image.Image, path: str, **kw):
    p = ROOT / path
    p.parent.mkdir(parents=True, exist_ok=True)
    img.save(p, **kw)


save(full(512), "design/icon-512.png")
save(full(256), "app/src/desktopMain/resources/icon.png")
save(full(512), "app/icons/icon.png")
sizes = [16, 20, 24, 32, 40, 48, 64, 128, 256]
save(full(256), "app/icons/icon.ico", sizes=[(s, s) for s in sizes], append_images=[full(s) for s in sizes[:-1]])
# Adaptives Android-Icon: 108 dp bei xxxhdpi, Motiv mit Luft innerhalb der Sicherheitszone (Radius 33 dp).
save(foreground(432, 0.67), "app/src/androidMain/res/drawable-xxxhdpi/ic_launcher_foreground.png")

(ROOT / "design/icon.svg").write_text(f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 512 512">
  <mask id="m" maskUnits="userSpaceOnUse" x="0" y="0" width="512" height="512">
    <rect x="106" y="112" width="300" height="234" rx="56" fill="#fff"/>
    <path d="M160 330h80l-80 74z" fill="#fff" stroke="#fff" stroke-width="16" stroke-linejoin="round"/>
    <path d="M318 177 188 229l130 52" fill="none" stroke="#000" stroke-width="20"/>
    <circle cx="188" cy="229" r="30"/><circle cx="318" cy="177" r="30"/><circle cx="318" cy="281" r="30"/>
  </mask>
  <rect width="512" height="512" rx="92" fill="#06090d"/>
  <rect width="512" height="512" fill="#5def88" mask="url(#m)" transform="translate(0 -6)"/>
</svg>
''', encoding="utf-8", newline="\n")

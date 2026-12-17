"""Генерирует картинки мастера установки Ftune (BMP, для Inno Setup). Запуск: python make_wizard_images.py"""
from PIL import Image, ImageDraw, ImageFont, ImageFilter

BG_TOP, BG_BOTTOM = (34, 22, 48), (12, 9, 20)   # тёмный фон
GLOW = (224, 81, 125)                           # акцент в духе темы «Вино»
ICON = Image.open("icon.png").convert("RGBA")
BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"
REG = "/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf"

def gradient(w, h):
    img = Image.new("RGB", (w, h))
    px = img.load()
    for y in range(h):
        t = y / (h - 1)
        c = tuple(int(BG_TOP[i] + (BG_BOTTOM[i] - BG_TOP[i]) * t) for i in range(3))
        for x in range(w):
            px[x, y] = c
    return img

def glow(img, cx, cy, r, alpha):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse((cx - r, cy - r, cx + r, cy + r), fill=GLOW + (alpha,))
    layer = layer.filter(ImageFilter.GaussianBlur(r * 0.6))
    return Image.alpha_composite(img.convert("RGBA"), layer)

def paste_icon(img, size, cx, cy):
    # иконка с чёрным фоном — скругляем углы, чтобы выглядела как значок приложения
    ic = ICON.resize((size, size), Image.LANCZOS)
    mask = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size * 4 - 1, size * 4 - 1), radius=size * 4 * 0.22, fill=255)
    ic.putalpha(mask.resize((size, size), Image.LANCZOS))
    img.alpha_composite(ic, (cx - size // 2, cy - size // 2))

def large(w, h):
    s = w / 164
    img = glow(gradient(w, h), w // 2, int(h * 0.36), int(60 * s), 110)
    paste_icon(img, int(96 * s), w // 2, int(h * 0.36))
    d = ImageDraw.Draw(img)
    f1, f2 = ImageFont.truetype(BOLD, int(26 * s)), ImageFont.truetype(REG, int(11 * s))
    d.text((w // 2, int(h * 0.62)), "Ftune", font=f1, fill=(245, 225, 234), anchor="mm")
    d.text((w // 2, int(h * 0.62 + 30 * s)), "Music player", font=f2, fill=(190, 160, 176), anchor="mm")
    return img.convert("RGB")

def small(n):
    img = glow(gradient(n, n), n // 2, n // 2, int(n * 0.35), 90)
    paste_icon(img, int(n * 0.78), n // 2, n // 2)
    return img.convert("RGB")

for w, h in ((164, 314), (246, 472), (328, 628)):
    large(w, h).save(f"wizard-large-{w}.bmp")
for n in (55, 83, 110):
    small(n).save(f"wizard-small-{n}.bmp")

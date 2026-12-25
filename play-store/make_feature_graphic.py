from PIL import Image, ImageDraw, ImageFont, ImageFilter
import numpy as np

W, H, S = 1024, 500, 3  # supersample
OUT = "/workspace/jesd-calculator-android/play-store/feature-graphic-1024x500.png"
ICON = "/workspace/jesd-calculator-android/play-store/icon-512.png"
INTER = "/usr/share/fonts/truetype/sand-box/google/Inter/Inter-VariableFont_opsz,wght.ttf"

def font(size, weight):
    f = ImageFont.truetype(INTER, size * S)
    try:
        f.set_variation_by_axes([min(32, max(14, size)), weight])
    except Exception:
        try: f.set_variation_by_name({700: "Bold", 600: "SemiBold", 500: "Medium"}.get(weight, "Regular"))
        except Exception: pass
    return f

# Background: diagonal gradient #012344 (top-left) -> #01305B (bottom-right)
c0 = np.array([0x01, 0x23, 0x44], float)
c1 = np.array([0x01, 0x30, 0x5B], float)
yy, xx = np.mgrid[0:H*S, 0:W*S]
t = (xx / (W*S) * 0.65 + yy / (H*S) * 0.35)[..., None]
bg = (c0 * (1 - t) + c1 * t)
# soft cyan glow behind the icon
gx, gy = 250 * S, 250 * S
d = np.sqrt((xx - gx) ** 2 + (yy - gy) ** 2) / (330 * S)
glow = np.clip(1 - d, 0, 1) ** 2
bg += glow[..., None] * np.array([0, 40, 70], float)
img = Image.fromarray(np.clip(bg, 0, 255).astype(np.uint8), "RGB").convert("RGBA")

# faint grid lines (echoes the icon's grid)
grid = Image.new("RGBA", img.size, (0, 0, 0, 0))
gd = ImageDraw.Draw(grid)
step = 40 * S
for x in range(0, W * S, step):
    gd.line([(x, 0), (x, H * S)], fill=(80, 190, 230, 14), width=S)
for y in range(0, H * S, step):
    gd.line([(0, y), (W * S, y)], fill=(80, 190, 230, 14), width=S)
img = Image.alpha_composite(img, grid)

# Icon on the left with rounded corners + shadow
icon_size = 380
icon = Image.open(ICON).convert("RGB").resize((icon_size * S, icon_size * S), Image.LANCZOS)
radius = int(icon_size * S * 0.20)
mask = Image.new("L", icon.size, 0)
ImageDraw.Draw(mask).rounded_rectangle([0, 0, icon.size[0] - 1, icon.size[1] - 1], radius=radius, fill=255)
ix, iy = 60 * S, (H - icon_size) // 2 * S
shadow = Image.new("RGBA", img.size, (0, 0, 0, 0))
sh = Image.new("RGBA", icon.size, (0, 0, 0, 150))
shadow.paste(sh, (ix, iy + 10 * S), mask)
shadow = shadow.filter(ImageFilter.GaussianBlur(18 * S))
img = Image.alpha_composite(img, shadow)
img.paste(icon, (ix, iy), mask)
# subtle rim
rim = Image.new("RGBA", img.size, (0, 0, 0, 0))
ImageDraw.Draw(rim).rounded_rectangle([ix, iy, ix + icon_size * S - 1, iy + icon_size * S - 1], radius=radius, outline=(90, 200, 240, 70), width=2 * S)
img = Image.alpha_composite(img, rim)

draw = ImageDraw.Draw(img)
tx = 490 * S

# Title
ft = font(60, 800)
draw.text((tx, 84 * S), "JESD Calculator", font=ft, fill=(255, 255, 255, 255))

# accent underline
tb = draw.textbbox((tx, 84 * S), "JESD Calculator", font=ft)
uy = tb[3] + 18 * S
draw.rounded_rectangle([tx, uy, tx + 96 * S, uy + 6 * S], radius=3 * S, fill=(255, 140, 26, 255))

# Subtitle (wrap to two lines if needed)
fs = font(30, 500)
sub_lines = ["JESD204B & JESD204C", "Lane Rate + Frame Mapping"]
sy = uy + 30 * S
for line in sub_lines:
    draw.text((tx, sy), line, font=fs, fill=(190, 222, 240, 255))
    sy += 42 * S

# Badges
fb = font(22, 600)
badges = ["64b/66b", "8b/10b", "L \u00d7 F Bitstream", "Save & Share"]
rows = [["64b/66b", "8b/10b"], ["L \u00d7 F Bitstream", "Save & Share"]]
by = sy + 22 * S
bh = 46 * S
pad = 18 * S
gap = 12 * S
for row in rows:
    bx = tx
    for b in row:
        bb = draw.textbbox((0, 0), b, font=fb)
        bw = bb[2] - bb[0] + 2 * pad
        draw.rounded_rectangle([bx, by, bx + bw, by + bh], radius=bh // 2,
                               fill=(8, 70, 110, 255), outline=(70, 200, 240, 200), width=2 * S)
        tw = bb[2] - bb[0]
        th = bb[3] - bb[1]
        draw.text((bx + pad - bb[0], by + (bh - th) / 2 - bb[1]), b, font=fb, fill=(225, 245, 255, 255))
        bx += bw + gap
    by += bh + gap

out = img.convert("RGBA").resize((W, H), Image.LANCZOS)
out.putalpha(255)
out.save(OUT, "PNG", optimize=True)
print(out.size, out.mode)

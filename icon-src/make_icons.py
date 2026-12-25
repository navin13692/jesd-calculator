from PIL import Image, ImageDraw
import numpy as np
from collections import deque
import os

SRC = '/workspace/jesd-calculator-android/icon-src/source.png'
RES = '/workspace/jesd-calculator-android/app/src/main/res'
NAVY = np.array([1, 48, 91], dtype=float)  # #01305B

src = np.array(Image.open(SRC).convert('RGB')).astype(float)
h, w, _ = src.shape

# exterior = near-white region connected to the corners
whiteish = src.min(axis=2) > 200
ext = np.zeros((h, w), bool)
q = deque([(0, 0), (0, w - 1), (h - 1, 0), (h - 1, w - 1)])
for p in q: ext[p] = True
while q:
    y, x = q.popleft()
    for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        ny, nx = y + dy, x + dx
        if 0 <= ny < h and 0 <= nx < w and not ext[ny, nx] and whiteish[ny, nx]:
            ext[ny, nx] = True
            q.append((ny, nx))

def dilate(m, k):
    for _ in range(k):
        n = m.copy()
        n[1:] |= m[:-1]; n[:-1] |= m[1:]; n[:, 1:] |= m[:, :-1]; n[:, :-1] |= m[:, 1:]
        m = n
    return m

band = dilate(ext, 6) & ~ext          # antialiased rim of the rounded square
art = ~ext & ~band                     # solid interior

alpha = np.zeros((h, w))
alpha[art] = 1.0
# estimate coverage on the rim: observed = a*navy + (1-a)*white
white = np.array([254.0, 254.0, 254.0])
est = ((white - src) / (white - NAVY)).mean(axis=2)
alpha[band] = np.clip(est[band], 0, 1)
# un-premultiply rim colour against white so no light halo remains
a = alpha[..., None]
rgb = src.copy()
safe = np.clip(a, 1e-3, 1)
unp = (src - (1 - safe) * white) / safe
rgb[band] = np.clip(unp[band], 0, 255)

fg_rgba = np.dstack([rgb, alpha * 255]).round().astype(np.uint8)
fg_img = Image.fromarray(fg_rgba, 'RGBA')

# full-bleed: composite onto navy (corners become navy)
full = Image.new('RGBA', (w, h), tuple(int(v) for v in NAVY) + (255,))
full.alpha_composite(fg_img)
full_rgb = full.convert('RGB')

def fg_canvas(size, frac):
    c = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    s = max(1, round(size * frac))
    a_ = fg_img.resize((s, s), Image.LANCZOS)
    off = (size - s) // 2
    c.alpha_composite(a_, (off, off))
    return c

def legacy(size, rounded):
    im = full_rgb.resize((size, size), Image.LANCZOS).convert('RGBA')
    if rounded:
        m = Image.new('L', (size * 4, size * 4), 0)
        ImageDraw.Draw(m).ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
        im.putalpha(m.resize((size, size), Image.LANCZOS))
    return im

FG_FRAC = float(os.environ.get('FG_FRAC', '0.60'))
dens = {'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
for d, k in dens.items():
    folder = os.path.join(RES, 'mipmap-' + d)
    os.makedirs(folder, exist_ok=True)
    fg_canvas(int(108 * k), FG_FRAC).save(os.path.join(folder, 'ic_launcher_foreground.png'))
    legacy(int(48 * k), False).save(os.path.join(folder, 'ic_launcher.png'))
    legacy(int(48 * k), True).save(os.path.join(folder, 'ic_launcher_round.png'))

os.makedirs('/workspace/jesd-calculator-android/play-store', exist_ok=True)
full_rgb.resize((512, 512), Image.LANCZOS).convert('RGBA').save('/workspace/jesd-calculator-android/play-store/icon-512.png')

# preview sheet: adaptive layers under circle / squircle masks, plus legacy
def masked(frac, shape):
    S = 432
    bg = Image.new('RGBA', (S, S), tuple(int(v) for v in NAVY) + (255,))
    bg.alpha_composite(fg_canvas(S, frac))
    # visible area is central 72/108
    vis = int(S * 72 / 108)
    o = (S - vis) // 2
    crop = bg.crop((o, o, o + vis, o + vis))
    m = Image.new('L', (vis * 4, vis * 4), 0)
    dr = ImageDraw.Draw(m)
    if shape == 'circle': dr.ellipse([0, 0, vis * 4 - 1, vis * 4 - 1], fill=255)
    else: dr.rounded_rectangle([0, 0, vis * 4 - 1, vis * 4 - 1], radius=vis * 4 * 0.28, fill=255)
    crop.putalpha(m.resize((vis, vis), Image.LANCZOS))
    return crop

tiles = []
for frac in (0.68, 0.60, 0.58):
    tiles.append((frac, masked(frac, 'circle'), masked(frac, 'squircle')))
sheet = Image.new('RGBA', (3 * 300, 640), (230, 230, 230, 255))
for i, (frac, c, s) in enumerate(tiles):
    sheet.alpha_composite(c, (i * 300 + 6, 6))
    sheet.alpha_composite(s, (i * 300 + 6, 310))
sheet.alpha_composite(legacy(192, False), (10, 440 + 120))
sheet.alpha_composite(legacy(192, True), (220, 560))
ps = Image.open('/workspace/jesd-calculator-android/play-store/icon-512.png').resize((192, 192))
sheet.alpha_composite(ps, (430, 560))
sheet.save('/workspace/jesd-calculator-android/icon-src/preview_icons.png')
print('exterior px', int(ext.sum()), 'rim px', int(band.sum()))

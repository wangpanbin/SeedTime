import os
from PIL import Image, ImageDraw

root = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
art = os.path.join(root, 'artwork')
res = os.path.join(root, 'app', 'src', 'main', 'res')
prev = os.path.join(art, 'preview')

LEGACY = {'mdpi': 48, 'hdpi': 72, 'xhdpi': 96, 'xxhdpi': 144, 'xxxhdpi': 192}
ADAPT = {'mdpi': 108, 'hdpi': 162, 'xhdpi': 216, 'xxhdpi': 324, 'xxxhdpi': 432}
SUBJECT_FRAC = 0.56

def rgba(name):
    return Image.open(os.path.join(art, name)).convert('RGBA')

def crop_alpha(img):
    return img.crop(img.getchannel('A').getbbox())

def place(img, size, frac):
    sub = crop_alpha(img)
    w, h = sub.size
    scale = size * frac / max(w, h)
    sub = sub.resize((max(1, round(w * scale)), max(1, round(h * scale))),
                      Image.LANCZOS)
    canvas = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    canvas.paste(sub, ((size - sub.size[0]) // 2, (size - sub.size[1]) // 2), sub)
    return canvas

def fill(img, size):
    return place(img, size, 1.0)

square = rgba('cut-sq2.png')
round_ = rgba('cut-rd3.png')
fg = rgba('cut-fg2.png')
mo = rgba('cut-mo7.png')
bg = Image.open(os.path.join(root, 'seedtime-icon-background.jpg')).convert('RGBA')

for density, size in LEGACY.items():
    d = os.path.join(res, 'mipmap-' + density)
    fill(square, size).save(os.path.join(d, 'ic_launcher.webp'),
                              'WEBP', quality=95, method=6)
    fill(round_, size).save(os.path.join(d, 'ic_launcher_round.webp'),
                             'WEBP', quality=95, method=6)

for density, size in ADAPT.items():
    d = os.path.join(res, 'mipmap-' + density)
    place(fg, size, SUBJECT_FRAC).save(
        os.path.join(d, 'ic_launcher_foreground.png'), 'PNG', optimize=True)
    place(mo, size, SUBJECT_FRAC).save(
        os.path.join(d, 'ic_launcher_monochrome.png'), 'PNG', optimize=True)
    bg.resize((size, size), Image.LANCZOS).save(
        os.path.join(d, 'ic_launcher_background.png'), 'PNG', optimize=True)

print('resources rewritten')

for size in (48, 96, 192):
    scale = size / 108.0
    comp = Image.alpha_composite(bg.resize((size, size), Image.LANCZOS),
                                 place(fg, size, SUBJECT_FRAC))
    mask = Image.new('L', (size, size), 0)
    d = ImageDraw.Draw(mask)
    r = 36 * scale
    d.ellipse([size / 2 - r, size / 2 - r, size / 2 + r, size / 2 + r], fill=255)
    comp.putalpha(mask)
    phone = Image.new('RGBA', (size, size), (235, 238, 240, 255))
    phone.alpha_composite(comp)
    phone.convert('RGB').save(os.path.join(prev, 'adaptive_%d.png' % size))

mono_preview = place(mo, 192, SUBJECT_FRAC)
mp = Image.new('RGBA', (192, 192), (32, 33, 36, 255))
mp.alpha_composite(mono_preview)
mp.convert('RGB').save(os.path.join(prev, 'monochrome_192.png'))

print('preview rewritten')
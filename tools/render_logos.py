"""Renders the console logos (tools/logos/*.svg, from Wikimedia Commons) into app/src/main/assets/ui/logos/*.webp.

Why: an SVG <img> is drawn on the WebView's main thread the first time it appears, which made the first visit
to Systems stall for ~250 ms on the Odin. Ready-made images draw instantly. Rendered 256 px tall (logos show at
up to 4.6rem), transparent, lossless WebP. Needs Google Chrome and Pillow.

    python tools/render_logos.py
"""
import os, re, subprocess, sys, tempfile
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC, OUT, H = os.path.join(ROOT, 'tools', 'logos'), os.path.join(ROOT, 'app', 'src', 'main', 'assets', 'ui', 'logos'), 256
CHROME = next(p for p in [r'C:\Program Files\Google\Chrome\Application\chrome.exe', '/usr/bin/google-chrome', '/Applications/Google Chrome.app/Contents/MacOS/Google Chrome'] if os.path.exists(p))

def aspect(svg):
    s = open(svg, encoding='utf-8', errors='ignore').read(4000)
    m = re.search(r'viewBox\s*=\s*"([^"]+)"', s)
    if m:
        v = [float(x) for x in re.split(r'[ ,]+', m.group(1).strip())]
        return v[2] / v[3]
    w, h = (re.search(r'\b%s\s*=\s*"([\d.]+)' % k, s) for k in ('width', 'height'))
    return float(w.group(1)) / float(h.group(1))

os.makedirs(OUT, exist_ok=True)
tmp = tempfile.mkdtemp()
for name in sorted(os.listdir(SRC)):
    if not name.endswith('.svg'): continue
    W = max(1, round(H * aspect(os.path.join(SRC, name))))
    page, shot = os.path.join(tmp, 'p.html'), os.path.join(tmp, 's.png')
    open(page, 'w').write(f'<html><body style="margin:0;background:transparent"><img src="file:///{os.path.join(SRC, name).replace(os.sep, "/")}" style="display:block;width:{W}px;height:{H}px"></body></html>')
    subprocess.run([CHROME, '--headless=new', '--disable-gpu', '--hide-scrollbars', '--default-background-color=00000000',
                    f'--window-size={W},{H}', f'--screenshot={shot}', 'file:///' + page.replace(os.sep, '/')], check=True, capture_output=True)
    im = Image.open(shot).convert('RGBA').crop((0, 0, W, H))
    out = os.path.join(OUT, name[:-4] + '.webp'); im.save(out, 'WEBP', lossless=True, quality=100, method=6)
    print(f'{name[:-4]:10} {W}x{H}  {os.path.getsize(out) // 1024} KB')

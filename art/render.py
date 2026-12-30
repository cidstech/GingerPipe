#!/usr/bin/env python3
"""Renders the SVG artwork to the PNGs the app uses. Needs Chromium: CHROME=/path/to/chrome art/render.py"""
import os, subprocess, tempfile, pathlib, sys
from concurrent.futures import ThreadPoolExecutor
here = pathlib.Path(__file__).parent; res = here.parent / 'app/src/main/res'
chrome = os.environ['CHROME']
D = {'ldpi': .75, 'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}
jobs = [('icon.svg', 512, 512, here / 'icon-512.png'), ('social.svg', 1280, 640, here / 'social.png'), ('wordmark.svg', 640, 180, here / 'wordmark.png'), ('wordmark_dark.svg', 640, 180, here / 'wordmark_dark.png'),
        ('tv_banner.svg', 320, 180, res / 'drawable-xhdpi/tv_banner.png')]
for d, s in D.items():
    jobs.append(('icon.svg', int(48 * s), int(48 * s), res / f'drawable-{d}/ic_launcher.png'))
    jobs.append(('stat.svg', int(24 * s), int(24 * s), res / f'drawable-{d}/ic_stat.png'))
for d in ('mdpi', 'hdpi', 'xhdpi', 'xxhdpi'):
    for n in ('wordmark', 'wordmark_dark'): jobs.append((n + '.svg', round(26 * D[d] * 640 / 180), int(26 * D[d]), res / f'drawable-{d}/{n}.png'))
def run(j):
    src, w, h, out = j
    out.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory() as t:
        page = pathlib.Path(t) / 'p.html'
        page.write_text(f'<style>*{{margin:0}}svg{{display:block;width:{w}px;height:{h}px}}</style>' + (here / src).read_text())
        subprocess.run([chrome, '--headless', '--disable-gpu', '--hide-scrollbars', '--default-background-color=00000000', f'--user-data-dir={t}/u',
                        f'--window-size={w},{h}', f'--screenshot={out}', page.as_uri()], check=True, capture_output=True, timeout=60)
with ThreadPoolExecutor(4) as ex: list(ex.map(run, jobs))
print(len(jobs), 'images')

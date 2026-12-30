#!/usr/bin/env python3
"""Renders the SVGs here to the PNGs the app uses.

Needs Chromium and ffmpeg: CHROME=/path/to/chrome art/render.py
"""
import os
import pathlib
import subprocess
import tempfile

HERE = pathlib.Path(__file__).resolve().parent
RES = HERE.parent / 'app/src/main/res'
DENSITIES = {'ldpi': .75, 'mdpi': 1, 'hdpi': 1.5, 'xhdpi': 2, 'xxhdpi': 3, 'xxxhdpi': 4}


def render(svg, w, h, out):
    with tempfile.TemporaryDirectory() as tmp:
        page = pathlib.Path(tmp) / 'page.html'
        page.write_text(f'<base href="{HERE.as_uri()}/"><style>@font-face{{font-family:Art;src:url(Roboto-Regular.ttf)}}'
                        f'*{{margin:0}}svg{{display:block;width:{w}px;height:{h}px}}</style>' + (HERE / svg).read_text())
        subprocess.run([os.environ['CHROME'], '--headless', '--disable-gpu', '--hide-scrollbars', '--allow-file-access-from-files',
                        '--default-background-color=00000000', f'--user-data-dir={tmp}/profile', f'--window-size={w},{h}',
                        f'--screenshot={out}', page.as_uri()], check=True, capture_output=True, timeout=60)


def scale(src, size, out):
    # Premultiply, or the transparent edge bleeds into the picture.
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', src, '-vf',
                    f'format=gbrap,premultiply=inplace=1,scale={size}:{size}:flags=area,unpremultiply=inplace=1,format=rgba', out], check=True)


with tempfile.TemporaryDirectory() as tmp:
    for name, dp in (('icon', 48), ('stat', 24)):
        master = f'{tmp}/{name}.png'
        render(f'{name}.svg', 1024, 1024, master)
        for density, factor in DENSITIES.items():
            scale(master, round(dp * factor), RES / f'drawable-{density}' / {'icon': 'ic_launcher.png', 'stat': 'ic_stat.png'}[name])
        if name == 'icon':
            scale(master, 512, HERE / 'icon-512.png')
render('tv_banner.svg', 320, 180, RES / 'drawable-xhdpi/tv_banner.png')
render('social.svg', 1280, 640, HERE / 'social.png')

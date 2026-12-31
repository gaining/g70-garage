#!/usr/bin/env python3
"""App icon: the engine-light outline over a pulse line. Usage: make_icon.py <res-dir> <store-icon.png>"""
import os, sys
from PIL import Image, ImageDraw
S = 384
img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
d = ImageDraw.Draw(img)
d.rounded_rectangle((26, 26, S - 26, S - 26), radius=60, fill=(20, 40, 54, 255), outline=(74, 163, 200, 255), width=10)
A = (240, 176, 64, 255)
body = [(112, 150), (150, 150), (150, 122), (236, 122), (236, 150), (268, 150), (268, 184), (292, 184), (292, 160), (314, 160),
        (314, 250), (292, 250), (292, 226), (268, 226), (268, 264), (150, 264), (112, 230), (112, 206), (92, 206), (92, 240), (72, 240),
        (72, 150), (92, 150), (92, 184), (112, 184)]
d.line(body + body[:2], fill=A, width=14, joint="curve")
d.line([(168, 122), (168, 100), (218, 100), (218, 122)], fill=A, width=14, joint="curve")
d.line([(136, 208), (166, 208), (182, 176), (204, 238), (220, 208), (246, 208)], fill=(255, 255, 255, 255), width=11, joint="curve")
for n, px in (("mdpi", 48), ("hdpi", 72), ("xhdpi", 96)):
    p = os.path.join(sys.argv[1], "drawable-" + n); os.makedirs(p, exist_ok=True)
    img.resize((px, px), Image.LANCZOS).save(os.path.join(p, "ic_launcher.png"), optimize=True)
# For the NEMESIS store and package lists: without the empty edge, so it fills its square
img.crop((21, 21, S - 21, S - 21)).resize((256, 256), Image.LANCZOS).save(sys.argv[2], optimize=True)

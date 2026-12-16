"""Instanțiază fontul variabil woff în TTF-uri statice: fonts.py <in.woff> <out_dir>."""
import sys
from fontTools.ttLib import TTFont
from fontTools.varLib.instancer import instantiateVariableFont

src, out = sys.argv[1], sys.argv[2]
for w in (400, 700, 800):
    f = instantiateVariableFont(TTFont(src), {"wght": w})
    f.flavor = None
    f.save(f"{out}/jakarta_{w}.ttf")

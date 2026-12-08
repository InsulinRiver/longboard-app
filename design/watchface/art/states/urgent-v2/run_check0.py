import sys
from pathlib import Path
HERE=Path(__file__).resolve().parent
sys.path.insert(0,str(HERE)); sys.path.insert(0,str(HERE.parent.parent))
import lib_urgent as L
from lib_urgent import State
import render_watchface_v8 as v8, render_watchface_aod_v5 as a5
from render_watchface import FACE, SS
from PIL import ImageChops
import numpy as np
def md(a,b): return int(np.array(ImageChops.difference(a.convert("RGBA"),b.convert("RGBA"))).max())
ra,_=v8.render_face_v8(FACE*SS); rb,_=a5.render_face_aod(FACE*SS)
ga,_=L.render_active(State()); gb,_=L.render_aod(State())
print("identity v8", md(ra,ga), "aod-v5", md(rb,gb))

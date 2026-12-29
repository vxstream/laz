#!/usr/bin/env python3
"""Иконка «лаза»: вложенные «печенья» — проход с огоньком в глубине."""
import math, sys
res = sys.argv[1]
def cookie(cx, cy, r, n=9, a=.075, rot=0., pts=180):
    P = []
    for i in range(pts):
        t = 2*math.pi*i/pts; rr = r*(1+a*math.cos(n*t))/(1+a)
        P.append((cx+rr*math.cos(t+rot), cy+rr*math.sin(t+rot)))
    s = f"M{P[0][0]:.2f},{P[0][1]:.2f}"
    for i in range(0, pts, 3):  # Catmull-Rom → Безье
        p0, p1, p2, p3 = P[i-3], P[i], P[(i+3) % pts], P[(i+6) % pts]
        s += f"C{p1[0]+(p2[0]-p0[0])/6:.2f},{p1[1]+(p2[1]-p0[1])/6:.2f} {p2[0]-(p3[0]-p1[0])/6:.2f},{p2[1]-(p3[1]-p1[1])/6:.2f} {p2[0]:.2f},{p2[1]:.2f}"
    return s+"Z"
RINGS = [(33, "#FFFF8A5C"), (25.5, "#FFFFB08A"), (18.5, "#FFFFD9C2"), (12, "#FFFFF6EE")]
def vec(paths, w=108): return f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="{w}dp" android:height="{w}dp" android:viewportWidth="108" android:viewportHeight="108">\n' + "\n".join(paths) + "\n</vector>\n"
def p(d, c, rule=""): return f'  <path android:pathData="{d}" android:fillColor="{c}"{rule}/>'
fg = [p(cookie(54+i*1.6, 54+i*1.6, r, rot=i*.17), c) for i, (r, c) in enumerate(RINGS)]
open(f"{res}/drawable/ic_fg.xml", "w").write(vec(fg))
mono = cookie(54, 54, 33) + cookie(55.6, 55.6, 24, rot=.17)
in2 = cookie(57, 57, 13.5, rot=.4)
eo = ' android:fillType="evenOdd"'
open(f"{res}/drawable/ic_mono.xml", "w").write(vec([p(mono, "#FF000000", eo), p(in2, "#FF000000")]))
def st(d): return d
s = 24/72.
def tr(cx, cy, r, rot=0.): return cookie(12+(cx-54)*s*.98, 12+(cy-54)*s*.98, r*s*.98, rot=rot)
open(f"{res}/drawable/ic_stat.xml", "w").write(f'<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n{p(tr(54,54,33)+tr(55.6,55.6,22,.17),"#FFFFFFFF",eo)}\n{p(tr(57,57,12,.4),"#FFFFFFFF")}\n</vector>\n')
open(f"{res}/mipmap-anydpi-v26/ic_launcher.xml", "w").write('<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n  <background android:drawable="@color/ic_bg"/>\n  <foreground android:drawable="@drawable/ic_fg"/>\n  <monochrome android:drawable="@drawable/ic_mono"/>\n</adaptive-icon>\n')

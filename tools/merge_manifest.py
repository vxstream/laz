#!/usr/bin/env python3
"""Вливает в манифест приложения компоненты из manifest'ов библиотек (провайдеры, сервисы, permissions)."""
import sys, os, glob, xml.etree.ElementTree as ET
A = "http://schemas.android.com/apk/res/android"; T = "http://schemas.android.com/tools"
ET.register_namespace("android", A); ET.register_namespace("tools", T)
main, libs, out = sys.argv[1:4]
tree = ET.parse(main); root = tree.getroot(); app = root.find("application"); pkg = root.get("package"); N = f"{{{A}}}name"
SKIP = {"com.journeyapps.barcodescanner.CaptureActivity"}
have = {(e.tag, e.get(N)) for e in list(root) + list(app)}
for f in sorted(glob.glob(libs + "/*/AndroidManifest.xml")):
    s = open(f, encoding="utf8").read().replace("${applicationId}", pkg); r = ET.fromstring(s); lp = r.get("package", "")
    def name(e):
        n = e.get(N) or ""
        if n.startswith("."): n = lp + n; e.set(N, n)
        return n
    for e in r:
        if e.tag in ("uses-permission", "permission", "uses-feature", "queries"):
            k = (e.tag, e.get(N))
            if e.tag == "queries" or k not in have: root.insert(0, e); have.add(k)
    la = r.find("application")
    for e in (la if la is not None else []):
        k = (e.tag, name(e))
        if k[1] in SKIP: continue
        if k in have:  # провайдер startup приходит из нескольких библиотек — склеиваем meta-data
            dst = next(x for x in app if x.tag == e.tag and x.get(N) == k[1]); seen = {m.get(N) for m in dst.iter("meta-data")}
            for m in e: 
                if m.get(N) not in seen: dst.append(m)
        else: app.append(e); have.add(k)
for e in root.iter():
    for k in [k for k in e.attrib if k.startswith("{" + T)]: del e.attrib[k]
tree.write(out, encoding="utf-8", xml_declaration=True)
print("manifest:", sorted(k[1] for k in have if k[1])[:60])

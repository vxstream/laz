#!/usr/bin/env python3
"""Material Symbols Rounded (SVG) → один Kotlin-файл с ленивыми ImageVector. usage: gen_icons.py <svg_dir> <out.kt>"""
import sys, re, os
src, out = sys.argv[1:3]
NAMES = "home dns settings add content_paste qr_code_scanner link speed bolt refresh more_vert search close check star delete share content_copy edit arrow_back chevron_right palette apps alt_route tune terminal info public lock swap_vert arrow_downward arrow_upward support_agent open_in_new dark_mode light_mode autorenew travel_explore warning error sort router qr_code expand_more auto_awesome history campaign cloud_download block shield vpn_lock timer key hub contrast animation vibration dynamic_feed smartphone notifications language undo favorite rocket_launch power_settings_new wifi_off pause play_arrow".split()
FILL = {"home", "dns", "settings", "star", "bolt", "favorite", "shield"}
L = ["// Сгенерировано tools/gen_icons.py из Material Symbols Rounded (Apache 2.0). Не править руками.", "package app.laz.ui", "",
"import androidx.compose.ui.graphics.Color", "import androidx.compose.ui.graphics.SolidColor", "import androidx.compose.ui.graphics.vector.ImageVector", "import androidx.compose.ui.graphics.vector.PathParser", "import androidx.compose.ui.unit.dp", "",
"private fun sym(d: String) = lazy(LazyThreadSafetyMode.NONE) {", "    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 960f, viewportHeight = 960f)",
"        .addGroup(translationY = 960f).addPath(PathParser().parsePathString(d).toNodes(), fill = SolidColor(Color.Black)).clearGroup().build()", "}", "", "object Ico {"]
def cc(n): return "".join(p.capitalize() for p in n.split("_"))
for n in NAMES:
    for st in (["default", "fill1"] if n in FILL else ["default"]):
        d = " ".join(re.findall(r'<path d="([^"]+)"', open(f"{src}/{n}.{st}.svg").read()))
        L.append(f'    val {cc(n)}{"Fill" if st=="fill1" else ""} by sym("{d}")')
L += ["}", ""]
open(out, "w").write("\n".join(L)); print(len(L))

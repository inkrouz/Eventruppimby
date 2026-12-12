#!/usr/bin/env python3
"""Генерирует в hud_screen.json плашки названия на каждую ширину текста (шаг 2 единицы).
Клиент неверно считает ширину цветного текста, поэтому ширину плашки задаёт плагин: он шлёт tip с меткой
TAG + два hex-кода (половина ширины названия в единицах), а плашка нужной ширины включается по этой метке.
Шрифт моноширинный: символ шире на CHAR_U единиц при font_scale 0.9. Запуск: python3 tools/gen_name_plates.py"""
import copy, json, math, os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PATH = os.path.join(ROOT, "resourcepack", "RuppimHud", "ui", "hud_screen.json")
TAG = "§0§1§2§r"
HEX = "0123456789abcdef"
KMIN, KMAX = 5, 102   # плашки шириной 2*k единиц: от 10 до 204 (шаг 2)
# ширину считает плагин (Hud.plateUnits): кириллица ~4.1 ед., латиница/цифры/скобки ~2.93 ед. при font_scale 0.9, 1 ед. = 3px


def tag(k):
    return TAG + "§" + HEX[k // 16] + "§" + HEX[k % 16]


ui = json.load(open(PATH, encoding="utf8"))
ctrls = ui["hud_tip_text"]["controls"]
base = None
for c in ctrls:
    for k, v in c.items():
        if k == "event" or k.startswith("event_"):
            base = base or v
rest = [c for c in ctrls if not any(k == "event" or k.startswith("event_") for k in c)]
out = []
for k in range(KMIN, KMAX + 1):
    ev = copy.deepcopy(base)
    t = tag(k)
    ev["size"] = [2 * k, "100%cm + 5px"]
    ev["bindings"][1]["source_property_name"] = "(not (#tip_text = (#tip_text - '%s')))" % t
    lab = ev["controls"][0]["event_label"]
    lab["bindings"][1]["source_property_name"] = "(#tip_text - '%s')" % t
    out.append({"event_%d" % k: ev})
ui["hud_tip_text"]["controls"] = out + rest
json.dump(ui, open(PATH, "w", encoding="utf8"), indent=2, ensure_ascii=False)
print("плашек названия:", KMAX - KMIN + 1)

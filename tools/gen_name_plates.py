#!/usr/bin/env python3
"""Генерирует в hud_screen.json плашки названия на каждую длину текста (1..MAXN символов).
Клиент неверно считает ширину цветного текста, поэтому ширину плашки задаёт плагин: он шлёт tip с меткой
TAG + два hex-кода (длина названия без цветовых кодов), а плашка нужной ширины включается по этой метке.
Шрифт моноширинный: символ шире на CHAR_U единиц при font_scale 0.9. Запуск: python3 tools/gen_name_plates.py"""
import copy, json, math, os

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PATH = os.path.join(ROOT, "resourcepack", "RuppimHud", "ui", "hud_screen.json")
TAG = "§0§1§2§r"
HEX = "0123456789abcdef"
MAXN = 48
CHAR_U = 3.75   # ширина символа в единицах интерфейса (замер: 11.97px при 3.2px на единицу)
PAD = 5         # отступы вокруг текста, единиц


def tag(n):
    return TAG + "§" + HEX[n // 16] + "§" + HEX[n % 16]


ui = json.load(open(PATH, encoding="utf8"))
ctrls = ui["hud_tip_text"]["controls"]
base = None
for c in ctrls:
    for k, v in c.items():
        if k == "event" or k.startswith("event_"):
            base = base or v
rest = [c for c in ctrls if not any(k == "event" or k.startswith("event_") for k in c)]
out = []
for n in range(1, MAXN + 1):
    ev = copy.deepcopy(base)
    t = tag(n)
    ev["size"] = [math.ceil(CHAR_U * n) + PAD, "100%cm + 5px"]
    ev["bindings"][1]["source_property_name"] = "(not (#tip_text = (#tip_text - '%s')))" % t
    lab = ev["controls"][0]["event_label"]
    lab["bindings"][1]["source_property_name"] = "(#tip_text - '%s')" % t
    out.append({"event_%d" % n: ev})
ui["hud_tip_text"]["controls"] = out + rest
json.dump(ui, open(PATH, "w", encoding="utf8"), indent=2, ensure_ascii=False)
print("плашек названия:", MAXN)

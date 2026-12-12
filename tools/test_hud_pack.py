#!/usr/bin/env python3
"""Проверки ресурспака RuppimHud: python3 tools/test_hud_pack.py (после tools/make_hud_pack.py)."""
import json, os, re, struct, sys, zipfile, zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK = os.path.join(ROOT, "resourcepack", "RuppimHud")
FAILS = []


def check(cond, msg):
    print(("ok   " if cond else "FAIL ") + msg)
    if not cond:
        FAILS.append(msg)


def first(ctrl_list):
    (name, body), = ctrl_list.items()
    return name, body


def pad(expr):
    if isinstance(expr, int):
        return 0
    if re.fullmatch(r"\d+%cm?", expr):
        return 0
    m = re.fullmatch(r"\d+%cm?\s*([+-]\s*\d+)px", expr)
    return int(m.group(1).replace(" ", "")) if m else None


def png_alpha(path):
    data = open(path, "rb").read()
    pos, idat, w, h = 8, b"", 0, 0
    while pos < len(data):
        ln, tag = struct.unpack(">I4s", data[pos:pos + 8])
        body = data[pos + 8:pos + 8 + ln]
        if tag == b"IHDR":
            w, h = struct.unpack(">II", body[:8])
        elif tag == b"IDAT":
            idat += body
        pos += 12 + ln
    raw = zlib.decompress(idat)
    stride = 1 + w * 4
    return w, h, [[raw[y * stride + 1 + x * 4 + 3] for x in range(w)] for y in range(h)]


ui = json.load(open(os.path.join(PACK, "ui", "hud_screen.json"), encoding="utf8"))
plates = {}
for root in ("hud_actionbar_text", "hud_tip_text"):
    ev = next(v for c in ui[root]["controls"] for k, v in c.items() if k == "event" or k.startswith("event_"))
    plates[root] = ev
    label_name, label = first(ev["controls"][0])
    check(ev["type"] == "image" and ev["texture"].endswith("ruppim_event_plate"), f"{root}: плашка - image с текстурой плашки")
    check(len(ev["controls"]) == 1 and label["type"] == "label", f"{root}: текст лежит ВНУТРИ плашки (а не рядом)")
    if root == "hud_tip_text":
        check(label["anchor_from"] == "left_middle" and label["anchor_to"] == "left_middle", f"{root}: текст прижат к левому краю плашки")
    else:
        check(label["anchor_from"] == "center" and label["anchor_to"] == "center", f"{root}: текст привязан к центру плашки")
    # у названия метка на 2px шире видимого текста справа, это гасится смещением на 1px (текст по центру плашки)
    want = [2, 0] if root == "hud_tip_text" else [0, 0]
    check(label.get("offset", [0, 0]) == want, f"{root}: смещение текста {want}")
    check(label["text_alignment"] == ("left" if root == "hud_tip_text" else "center"), f"{root}: выравнивание текста")
    check(ev["anchor_from"] == "top_right" and ev["anchor_to"] == "top_right", f"{root}: плашка в правом верхнем углу")
    pw, ph = pad(ev["size"][0]), pad(ev["size"][1])
    if root == "hud_tip_text":
        pw = 0  # у названия ширина задана числом на каждую длину текста (см. ниже)
    check(pw is not None and -15 <= pw <= 12, f"{root}: ширина плашки = текст + {pw}px")
    check(ph is not None and 2 <= ph <= 14, f"{root}: высота плашки = текст + {ph}px")

variants = [v for c in ui["hud_tip_text"]["controls"] for k, v in c.items() if k.startswith("event_")]
widths = [v["size"][0] for v in variants]
check(len(variants) == 48 and all(isinstance(x, int) for x in widths) and widths == sorted(widths) and len(set(widths)) == 48,
      "плашки названия: 48 вариантов, ширина растёт с длиной текста")
for n, v in enumerate(variants, 1):
    tg = "§0§1§2§r§" + "0123456789abcdef"[n // 16] + "§" + "0123456789abcdef"[n % 16]
    if (tg not in v["bindings"][1]["source_property_name"]) or (tg not in v["controls"][0]["event_label"]["bindings"][1]["source_property_name"]):
        check(False, f"метка длины {n} на месте")
        break
else:
    check(True, "у каждой плашки названия своя метка длины")
check(pad(plates["hud_tip_text"]["size"][1]) <= pad(plates["hud_actionbar_text"]["size"][1]),
      "плашка координат крупнее плашки названия")
check(next(iter(plates["hud_actionbar_text"]["controls"][0].values()))["font_scale_factor"] <= 1.0,
      "текст координат не крупнее обычного")
y1, y2 = plates["hud_tip_text"]["offset"][1], plates["hud_actionbar_text"]["offset"][1]
check(plates["hud_tip_text"]["offset"][0] == plates["hud_actionbar_text"]["offset"][0] and plates["hud_tip_text"]["offset"][0] < 0,
      "обе плашки сдвинуты влево от края и стоят вровень справа")
check(y2 > y1, "плашка координат ниже плашки названия")

w, h, a = png_alpha(os.path.join(PACK, "textures", "ui", "ruppim_event_plate.png"))
full = a[h // 2][w // 2]
corners = [a[0][0], a[0][w - 1], a[h - 1][0], a[h - 1][w - 1]]
check((w, h) == (16, 16), "текстура плашки 16x16")
check(all(0 < c < full for c in corners), f"углы только слегка срезаны (альфа {corners[0]} из {full}), не вырезаны")
check(all(a[y][x] == full for y in range(h) for x in range(w) if (x, y) not in ((0, 0), (w - 1, 0), (0, h - 1), (w - 1, h - 1))),
      "кроме 4 угловых пикселей плашка однородная")

man = json.load(open(os.path.join(PACK, "manifest.json"), encoding="utf8"))
check(man["header"]["version"] == man["modules"][0]["version"], "версия пака одинаковая в header и modules")
check(man["header"]["version"] > [3, 25, 0], f"версия пака поднята ({man['header']['version']}), клиент подхватит новую")

mc = os.path.join(ROOT, "RuppimHud.mcpack")
with zipfile.ZipFile(mc) as z:
    names = set(z.namelist())
    for base, _, files in os.walk(PACK):
        for f in files:
            full_p = os.path.join(base, f)
            rel = os.path.relpath(full_p, PACK).replace(os.sep, "/")
            check(rel in names and z.read(rel) == open(full_p, "rb").read(), f"в RuppimHud.mcpack актуальный {rel}")

# выражения биндингов: вычитание только в скобках, скобки сбалансированы (цепочка a - b - c клиент не принимает)
def walk(o):
    if isinstance(o, dict):
        for k, v in o.items():
            if k == "source_property_name" and isinstance(v, str):
                yield v
            yield from walk(v)
    elif isinstance(o, list):
        for v in o:
            yield from walk(v)

for ex in walk(ui):
    check(ex.count("(") == ex.count(")") and not re.search(r"'\s*-\s*'[^()]*'\s*-\s*'", ex), "биндинг со скобками: " + ex[:50])

sys.exit(1 if FAILS else 0)

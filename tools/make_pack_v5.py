#!/usr/bin/env python3
"""RuppimBoss v5: когти вместо оружия, новая текстура (развёртка на каждую грань), удары когтями. Нужен Pillow."""
import json, os, random, zipfile
from PIL import Image, ImageDraw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
PACK = os.path.join(ROOT, "resourcepack", "RuppimBoss")
GEO = os.path.join(PACK, "models/entity/ruppim_boss.geo.json")
ANI = os.path.join(PACK, "animations/ruppim_boss.animation.json")
rnd = random.Random(11)
S, W = 3, 1024


def load(p):
    with open(p, encoding="utf8") as f: return json.load(f)


def save(p, d):
    with open(p, "w", encoding="utf8") as f: json.dump(d, f, ensure_ascii=False, indent=1)


geo = load(GEO)
g = geo["minecraft:geometry"][0]
bones = {b["name"]: b for b in g["bones"]}


def cube(o, s, mat, rot=None, pivot=None):
    c = {"origin": o, "size": s, "mat": mat}
    if rot: c["rotation"], c["pivot"] = rot, pivot
    return c


bones["weapon_r"]["cubes"] = []
for side, xs, thumb in (("r", (-16.4, -13.4, -10.4), -9.2), ("l", (8.8, 11.8, 14.8), 7.6)):
    claws = []
    for x in xs:
        claws += [cube([x, 2.0, -4.6], [1.7, 4.5, 2.2], "claw", [-14, 0, 0], [x + 0.85, 6, -3.5]),
                  cube([x + 0.25, -1.2, -6.2], [1.2, 4.0, 1.4], "claw", [-38, 0, 0], [x + 0.85, 2.6, -5]),
                  cube([x + 0.45, -2.6, -8.2], [0.8, 2.6, 0.8], "tip", [-62, 0, 0], [x + 0.85, -0.2, -7.4])]
    claws.append(cube([thumb, 4.5, -5.5], [1.6, 4.5, 1.8], "claw", [-35, 0, 0], [thumb + 0.8, 8.5, -4.5]))
    h = bones["hand_" + side]
    h["cubes"] = [c for c in h["cubes"] if c.get("mat") not in ("claw", "tip")] + claws
for side, sx in (("r", -1), ("l", 1)):
    a = bones["arm_" + side]
    a["cubes"] = [c for c in a["cubes"] if c.get("mat") != "horn"]
    for i, (dx, h) in enumerate(((11, 4), (14, 6.5), (17, 4.5))):
        x = sx * dx - 1.1
        a["cubes"].append(cube([x, 40, -1.1], [2.2, h, 2.2], "horn", [0, 0, sx * (12 + i * 12)], [x + 1.1, 40, 0]))

ARMOR_BONES = {"hips", "foot_r", "foot_l"}


def material(name, c):
    if "mat" in c: return c["mat"]
    w, h, d = c["size"]
    o = c["origin"]
    if name.startswith("horn"): return "horn"
    if name.startswith("skirt"): return "cloth" if w * h * d > 50 else "armor"
    if name in ("head", "jaw") and w <= 1.6: return "horn"
    if name == "head" and h == 1.6: return "eyes"
    if name == "body" and d <= 0.6: return "core"
    if name == "body" and (w >= 19 or d == 1.6): return "armor"
    if name == "body" and w == 2: return "horn"
    if name.startswith("arm_") and (w >= 10): return "armor"
    if name.startswith("forearm") and w == 10: return "armor"
    if name.startswith("shin") and (h <= 3): return "armor"
    if name.startswith("foot") and w == 2: return "claw"
    if name == "head" and (w >= 13): return "armor"
    return "armor" if name in ARMOR_BONES else "skin"


atlas = Image.new("RGBA", (W, W), (0, 0, 0, 0))
cur = [0, 0, 0]  # x, y, высота строки


def shade(col, k): return tuple(max(0, min(255, int(v * k))) for v in col) + (255,)


def paint(mat, w, h, face):
    base = {"skin": (92, 30, 28), "armor": (46, 40, 48), "horn": (205, 188, 150), "claw": (52, 38, 36),
            "tip": (255, 120, 30), "cloth": (96, 14, 18), "eyes": (28, 8, 8), "core": (150, 40, 10)}[mat]
    im = Image.new("RGBA", (w, h))
    px = im.load()
    light = {"up": 1.18, "down": 0.65, "north": 1.0, "south": 0.88, "east": 0.8, "west": 0.8}[face]
    coarse = [[rnd.uniform(0.86, 1.14) for _ in range(w // 5 + 2)] for _ in range(h // 5 + 2)]
    for y in range(h):
        for x in range(w):
            k = light * coarse[y // 5][x // 5] * rnd.uniform(0.94, 1.06) * (1.12 - 0.3 * y / max(1, h))
            if mat in ("horn", "claw"): k *= (1.15 - 0.55 * y / max(1, h)) if mat == "claw" else (0.55 + 0.6 * (1 - y / max(1, h)))
            if mat == "horn" and y % 7 == 0: k *= 0.75
            if mat == "cloth": k *= 0.8 + 0.3 * ((x // 4) % 2)
            if x < 1 or y < 1 or x >= w - 1 or y >= h - 1: k *= 0.6
            elif (x < 3 or y < 3) and mat == "armor": k *= 1.45
            px[x, y] = shade(base, k)
    d = ImageDraw.Draw(im)
    if mat in ("skin", "armor", "cloth") and w > 12 and h > 12:
        for _ in range(w * h // (700 if mat == "skin" else 1600)):
            pts = [(rnd.randrange(w), rnd.randrange(h))]
            for _ in range(5):
                pts.append((pts[-1][0] + rnd.randint(-5, 5), pts[-1][1] + rnd.randint(1, 6)))
            d.line(pts, fill=(150, 40, 8, 255), width=3)
            d.line(pts, fill=(255, 160, 40, 255), width=1)
    if mat == "armor" and w > 14 and h > 8:
        d.rectangle([2, h - 5, w - 3, h - 3], fill=(168, 126, 52, 255))
        for x in range(5, w - 4, 11): d.ellipse([x, 4, x + 3, 7], fill=(214, 175, 90, 255))
    if mat == "eyes" and face == "north":
        for cx in (w * 0.24, w * 0.76):
            d.ellipse([cx - 5, 0, cx + 5, h], fill=(255, 110, 10, 255))
            d.ellipse([cx - 2, 1, cx + 2, h - 2], fill=(255, 240, 150, 255))
    if mat == "core":
        for r, col in ((1.0, (180, 45, 5)), (0.68, (255, 120, 15)), (0.38, (255, 220, 100))):
            d.ellipse([w / 2 * (1 - r), h / 2 * (1 - r), w / 2 * (1 + r), h / 2 * (1 + r)], fill=col + (255,))
    return im


def place(im):
    w, h = im.size
    if cur[0] + w > W: cur[0], cur[1], cur[2] = 0, cur[1] + cur[2] + 1, 0
    assert cur[1] + h <= W, "атлас переполнен"
    at = (cur[0], cur[1])
    atlas.paste(im, at)
    cur[0] += w + 1
    cur[2] = max(cur[2], h)
    return at


for b in g["bones"]:
    for c in b.get("cubes", []):
        mat = material(b["name"], c)
        c["mat"] = mat
        w, h, d = c["size"]
        uv = {}
        for face, (a, bb) in (("north", (w, h)), ("south", (w, h)), ("east", (d, h)), ("west", (d, h)), ("up", (w, d)), ("down", (w, d))):
            pw, ph = max(2, round(a * S)), max(2, round(bb * S))
            x, y = place(paint(mat, pw, ph, face))
            uv[face] = {"uv": [x, y], "uv_size": [pw, ph]}
        c["uv"] = uv
        c.pop("mirror", None)

g["description"]["texture_width"] = g["description"]["texture_height"] = W
atlas.save(os.path.join(PACK, "textures/entity/ruppim_boss.png"))

# превью спереди (без поворотов кубов)
prev = Image.new("RGBA", (360, 440), (60, 60, 80, 255))
faces = [(c["origin"][2], c) for b in g["bones"] for c in b.get("cubes", [])]
for _, c in sorted(faces, key=lambda t: -t[0]):
    (x, y, z), (w, h, d), u = c["origin"], c["size"], c["uv"]["north"]
    crop = atlas.crop((u["uv"][0], u["uv"][1], u["uv"][0] + u["uv_size"][0], u["uv"][1] + u["uv_size"][1]))
    crop = crop.resize((max(1, round(w * 7)), max(1, round(h * 7))), 0)
    prev.alpha_composite(crop, (max(0, round(180 + x * 7)), max(0, round(420 - (y + h) * 7))))
prev.save("/tmp/boss_preview.png")

for b in g["bones"]:
    for c in b.get("cubes", []): c.pop("mat")
save(GEO, geo)

anim = load(ANI)
A = anim["animations"]


def K(*frames): return {f"{t:.2f}": {"post": [float(v) for v in val], "lerp_mode": "catmullrom"} for t, val in frames}


def rot(*frames): return {"rotation": K(*frames)}


Z = (0, 0, 0)
swipe = {
    "body": rot((0, Z), (0.34, (-10, 28, 0)), (0.52, (20, -30, 0)), (0.68, (16, -34, 0)), (1, Z)),
    "head": rot((0, Z), (0.34, (-8, -18, 0)), (0.52, (10, 18, 0)), (1, Z)),
    "jaw": rot((0, Z), (0.34, (8, 0, 0)), (0.52, (30, 0, 0)), (1, Z)),
    "arm_r": rot((0, Z), (0.34, (-125, 30, 45)), (0.52, (-55, -40, -5)), (0.68, (-10, -50, -15)), (1, Z)),
    "forearm_r": rot((0, Z), (0.34, (-55, 0, 0)), (0.52, (-10, 0, 0)), (1, Z)),
    "hand_r": rot((0, Z), (0.34, (-30, 0, 20)), (0.52, (25, 0, -20)), (1, Z)),
    "arm_l": rot((0, Z), (0.34, (15, 0, -20)), (0.52, (-30, 0, -30)), (1, Z)),
}


def mirror(bs):
    out = {}
    for n, ch in bs.items():
        m = n[:-2] + ("_l" if n.endswith("_r") else "_r") if n[-2:] in ("_l", "_r") else n
        out[m] = rot(*[(float(t), (k["post"][0], -k["post"][1], -k["post"][2])) for t, k in ch["rotation"].items()])
    return out


A["animation.ruppim_boss.attack"] = {"animation_length": 1.0, "override_previous_animation": True, "bones": swipe}
A["animation.ruppim_boss.attack_b"] = {"animation_length": 1.0, "override_previous_animation": True, "bones": mirror(swipe)}
if True:  # разовое ослабление отдачи модели
    for n in ("hurt_l", "hurt_r", "hurt_b", "hurt_heavy"):
        root = A["animation.ruppim_boss." + n]["bones"].get("root", {})
        for ch in root.values():
            for k in ch.values(): k["post"] = [round(v * 0.5, 2) for v in k["post"]]
save(ANI, anim)

man = load(os.path.join(PACK, "manifest.json"))
man["header"]["version"] = [1, 5, 0]
for m in man["modules"]: m["version"] = [1, 5, 0]
save(os.path.join(PACK, "manifest.json"), man)
with zipfile.ZipFile(os.path.join(ROOT, "RuppimBoss.mcpack"), "w", zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(PACK):
        for fn in sorted(files):
            full = os.path.join(base, fn)
            z.write(full, os.path.relpath(full, PACK))
print("ok", cur)

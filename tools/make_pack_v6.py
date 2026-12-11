#!/usr/bin/env python3
"""
RuppimBoss v6: качественная текстура + доработка модели + новые анимации с когтями.
Запуск после v3 и v5 (они уже применены к паку). Идемпотентный: можно запускать повторно.

Что делает:
  * модель: хвост из 3 сегментов (tail1..tail3) с шипом, шипы по хребту, длинные изогнутые когти
    (3 сегмента + раскалённый кончик) и шипы на костяшках;
  * текстура 2048x2048 (8 px на блок модели): процедурная чешуя с тенями в стыках, раскалённые
    лавовые прожилки, кованые пластины с фасками, царапинами, заклёпками и светящимися рунами,
    костяные рога с кольцами, обсидиановые когти с бликом и раскалёнными кончиками;
  * светящиеся места (прожилки, глаза, ядро, кончики когтей, руны) - через материал
    entity_emissive_alpha: чем меньше альфа пикселя, тем сильнее он светится в темноте;
  * анимации: claw_swipe / claw_swipe_l, cross_slash, pounce (наброс), frenzy (неистовство когтей),
    rake (разрыв земли), sharpen (точит когти), tail (хвост живёт всегда, поверх всего).
Нужен Pillow и numpy.
"""
import json, math, os, random, zipfile
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
PACK = os.path.join(ROOT, "resourcepack", "RuppimBoss")
GEO = os.path.join(PACK, "models/entity/ruppim_boss.geo.json")
ANI = os.path.join(PACK, "animations/ruppim_boss.animation.json")
ENT = os.path.join(PACK, "entity/ruppim_boss.entity.json")
TEX = os.path.join(PACK, "textures/entity/ruppim_boss.png")
VERSION = [2, 0, 0]
S, W = 8, 2048
rnd = random.Random(2026)
nrng = np.random.default_rng(2026)


def load(p):
    with open(p, encoding="utf8") as f:
        return json.load(f)


def save(p, d):
    with open(p, "w", encoding="utf8") as f:
        json.dump(d, f, ensure_ascii=False, indent=1)


# =====================================================================================
#  МОДЕЛЬ
# =====================================================================================
geo = load(GEO)
g = geo["minecraft:geometry"][0]
bones = {b["name"]: b for b in g["bones"]}


def cube(o, s, mat, rot=None, pivot=None):
    c = {"origin": [round(v, 3) for v in o], "size": [round(v, 3) for v in s], "mat": mat}
    if rot:
        c["rotation"], c["pivot"] = rot, [round(v, 3) for v in pivot]
    return c


def add_bone(name, parent, pivot, cubes):
    b = bones.get(name)
    if b is None:
        b = {"name": name, "parent": parent, "pivot": pivot, "cubes": []}
        g["bones"].append(b)
        bones[name] = b
    b["parent"], b["pivot"], b["cubes"] = parent, pivot, cubes


# --- старая классификация материалов (v5) для уже существующих кубов
ARMOR_BONES = {"hips", "foot_r", "foot_l"}


def material(name, c):
    if "mat" in c:
        return c["mat"]
    w, h, d = c["size"]
    if name.startswith("horn"): return "horn"
    if name.startswith("skirt"): return "cloth" if w * h * d > 50 else "armor"
    if name in ("head", "jaw") and w <= 1.6: return "horn"
    if name == "head" and h == 1.6: return "eyes"
    if name == "body" and d <= 0.6: return "core"
    if name == "body" and (w >= 19 or d == 1.6): return "armor"
    if name == "body" and w == 2: return "horn"
    if name.startswith("arm_") and (w >= 10): return "armor"
    if name.startswith("arm_") and abs(w - 2.2) < 0.01: return "horn"
    if name.startswith("forearm") and w == 10: return "armor"
    if name.startswith("shin") and (h <= 3): return "armor"
    if name.startswith("foot") and w == 2: return "claw"
    if name == "head" and (w >= 13): return "armor"
    return "armor" if name in ARMOR_BONES else "skin"


# убрать то, что добавляет этот скрипт (идемпотентность), и пометить материалы старых кубов
for b in g["bones"]:
    keep = []
    for c in b.get("cubes", []):
        if c.get("v6"):
            continue
        if b["name"].startswith("hand_") and "rotation" in c:
            continue  # когти v5 - пересобираем
        c["mat"] = material(b["name"], c)
        keep.append(c)
    b["cubes"] = keep


def v6(c):
    c["v6"] = True
    return c


def chain(x, y, z, segs):
    """сегменты когтя: каждый висит с конца предыдущего. segs: (ширина, длина, толщина, угол, мат).
    Угол наклона вперёд (вращение по x, минус = кончик уходит в -z, к врагу)."""
    out = []
    px, py, pz = x, y, z
    for w, ln, t, ang, mat in segs:
        o = [px - w / 2, py - ln, pz - t / 2]
        out.append(v6(cube(o, [w, ln, t], mat, [ang, 0, 0], [px, py, pz])))
        r = math.radians(ang)
        py, pz = py - ln * math.cos(r), pz + ln * math.sin(r)
    return out


# когти: 3 пальца по 3 сегмента + большой палец, шипы на костяшках
for side, xs, thumb in (("r", (-15.55, -12.55, -9.55), -8.4), ("l", (9.65, 12.65, 15.65), 8.4)):
    h = bones["hand_" + side]
    claws = []
    for x in xs:
        claws += chain(x, 6.2, -3.4, [(2.0, 5.2, 2.4, -8, "claw"), (1.5, 4.6, 1.7, -22, "claw"), (0.9, 3.6, 1.0, -38, "tip")])
        claws.append(v6(cube([x - 0.6, 14.0, -4.2], [1.2, 2.2, 1.2], "horn", [-30, 0, 0], [x, 14.0, -3.6])))  # костяшка
    claws += chain(thumb, 9.0, -4.4, [(1.8, 4.2, 2.0, -22, "claw"), (1.0, 3.2, 1.1, -40, "tip")])
    h["cubes"] += claws

# шипы по хребту
body = bones["body"]
for i, (y, hgt) in enumerate(((37.5, 4.5), (34.0, 5.5), (30.5, 4.8), (27.5, 3.6))):
    body["cubes"].append(v6(cube([-0.9, y, 6.2], [1.8, hgt, 1.8], "horn", [-58 + i * 4, 0, 0], [0, y, 7.0])))

# хвост
add_bone("tail1", "hips", [0, 22, 4.5], [
    v6(cube([-2.6, 18.6, 4.0], [5.2, 4.6, 8.0], "skin")),
    v6(cube([-0.8, 22.6, 6.0], [1.6, 2.6, 1.6], "horn", [-50, 0, 0], [0, 22.6, 6.8])),
])
add_bone("tail2", "tail1", [0, 20.6, 11.8], [
    v6(cube([-2.0, 17.2, 11.6], [4.0, 3.6, 7.4], "skin")),
    v6(cube([-0.7, 20.6, 13.6], [1.4, 2.2, 1.4], "horn", [-50, 0, 0], [0, 20.6, 14.3])),
])
add_bone("tail3", "tail2", [0, 19.0, 18.8], [
    v6(cube([-1.4, 16.4, 18.6], [2.8, 2.6, 6.4], "skin")),
    v6(cube([-0.9, 16.6, 24.6], [1.8, 2.0, 3.8], "claw", [8, 0, 0], [0, 17.6, 24.6])),
    v6(cube([-0.5, 17.0, 28.0], [1.0, 1.2, 2.4], "tip", [8, 0, 0], [0, 17.6, 28.0])),
])
g["description"]["visible_bounds_width"] = 7
g["description"]["visible_bounds_height"] = 6

# =====================================================================================
#  ТЕКСТУРА
# =====================================================================================


def vnoise(w, h, cell, rng):
    """value-noise со сглаживанием (bicubic)"""
    gw, gh = w // cell + 3, h // cell + 3
    grid = rng.random((gh, gw)).astype(np.float32)
    im = Image.fromarray((grid * 255).astype(np.uint8)).resize((gw * cell, gh * cell), Image.BICUBIC)
    ox, oy = rng.integers(0, cell), rng.integers(0, cell)
    return np.asarray(im, dtype=np.float32)[oy:oy + h, ox:ox + w] / 255.0


def fbm(w, h, base, rng, oct=4):
    acc, amp, tot, cell = np.zeros((h, w), np.float32), 1.0, 0.0, base
    for _ in range(oct):
        acc += vnoise(w, h, max(2, int(cell)), rng) * amp
        tot += amp
        amp *= 0.5
        cell /= 2
    return acc / tot


def voronoi(w, h, size, rng):
    """клетки чешуи: (расстояние до края клетки, случайное значение клетки)"""
    n = max(4, int(w * h / (size * size)))
    pts = rng.random((n, 2)) * [w, h]
    vals = rng.random(n)
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    d = np.full((h, w), 1e9, np.float32)
    d2 = np.full((h, w), 1e9, np.float32)
    idx = np.zeros((h, w), np.int32)
    for i, (px, py) in enumerate(pts):
        dd = (xx - px) ** 2 + ((yy - py) * 1.25) ** 2
        m = dd < d
        d2 = np.where(m, d, np.minimum(d2, dd))
        idx = np.where(m, i, idx)
        d = np.where(m, dd, d)
    edge = np.sqrt(d2) - np.sqrt(d)
    return edge, vals[idx], np.sqrt(d)


def mix(a, b, t):
    t = np.clip(t, 0, 1)[..., None]
    return a * (1 - t) + b * t


def col(*c):
    return np.array(c, np.float32)


LIGHT = {"up": 1.16, "down": 0.55, "north": 1.0, "south": 0.82, "east": 0.88, "west": 0.88}
LAVA_HOT, LAVA_MID, LAVA_DARK = col(255, 236, 150), col(255, 128, 24), col(150, 30, 6)


def lava_veins(w, h, rng, scale, width):
    """ридж-шум: тонкие ветвящиеся трещины. возвращает силу свечения 0..1"""
    n = fbm(w, h, scale, rng, 4)
    ridge = 1 - np.abs(n - 0.5) * 2
    return np.clip((ridge - (1 - width)) / width, 0, 1) ** 1.6


def finish(rgb, glow, face, w, h, ao=True, ao_k=0.55):
    """общий свет: освещение грани, мягкая затенённость у краёв, верх светлее; glow -> emissive alpha"""
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    k = np.full((h, w), LIGHT[face], np.float32)
    if face not in ("up", "down"):
        k *= 1.1 - 0.28 * (yy / max(1, h - 1))
    if ao:
        e = np.minimum(np.minimum(xx, w - 1 - xx), np.minimum(yy, h - 1 - yy))
        k *= 1 - ao_k * np.exp(-e / 2.2) * 0.6
    out = rgb * k[..., None]
    # свечение перекрывает тень
    out = mix(out, rgb, glow)
    a = 255 - np.clip(glow, 0, 1) * 215
    img = np.dstack([np.clip(out, 0, 255), a]).astype(np.uint8)
    return Image.fromarray(img, "RGBA")


def paint(mat, w, h, face, rng):
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
    glow = np.zeros((h, w), np.float32)
    if mat == "skin":
        edge, cv, _ = voronoi(w, h, 9, rng)
        n = fbm(w, h, 24, rng)
        base = mix(col(44, 14, 16), col(92, 30, 26), n * 0.8 + cv * 0.35)
        crev = np.clip(1 - edge / 1.6, 0, 1)
        hi = np.clip(1 - np.abs(edge - 2.6) / 1.2, 0, 1) * 0.25
        rgb = base * (1 - crev[..., None] * 0.65) + 40 * hi[..., None]
        # тлеющие стыки чешуи и лавовые прожилки
        v = lava_veins(w, h, rng, 34, 0.16) * (fbm(w, h, 40, rng) > 0.42)
        ember = crev * np.clip(fbm(w, h, 18, rng) - 0.55, 0, 1) * 2.2
        g = np.clip(np.maximum(v, ember * 0.8), 0, 1)
        lava = mix(mix(LAVA_DARK, LAVA_MID, g * 1.6), LAVA_HOT, g * 2 - 1.1)
        rgb = mix(rgb, lava, np.clip(g * 1.5, 0, 1))
        glow = np.clip(g * 1.3, 0, 1) * 0.95
    elif mat == "armor":
        n = fbm(w, h, 28, rng)
        brush = vnoise(w, h, 3, rng) * 0.12
        rgb = mix(col(26, 24, 32), col(64, 58, 72), n * 0.8 + brush)
        # фаска: светлый верх/лево, тёмный низ/право
        b = 3
        rgb = np.where(((yy < b) | (xx < b))[..., None], rgb * 1.75 + 14, rgb)
        rgb = np.where(((yy >= h - b) | (xx >= w - b))[..., None], rgb * 0.45, rgb)
        # царапины
        img_s = np.zeros((h, w), np.float32)
        for _ in range(max(1, w * h // 900)):
            x0, y0 = rng.integers(0, w), rng.integers(0, h)
            ang, ln = rng.uniform(-0.6, 0.6) + (math.pi if rng.random() < 0.5 else 0), rng.integers(6, 22)
            for t in range(ln):
                x, y = int(x0 + math.cos(ang) * t), int(y0 + math.sin(ang) * t * 0.5)
                if 0 <= x < w and 0 <= y < h:
                    img_s[y, x] = 1
        rgb = mix(rgb, col(150, 140, 160), img_s * 0.55)
        # золотая окантовка и заклёпки
        if w > 30 and h > 16:
            band = (yy >= h - 9) & (yy < h - 5) & (xx > 3) & (xx < w - 4)
            gold = mix(col(120, 80, 30), col(230, 180, 90), 1 - (yy - (h - 9)) / 4)
            rgb = np.where(band[..., None], gold, rgb)
            for cx in range(9, w - 6, 18):
                for cy in (6, ):
                    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2)
                    rv = d < 2.6
                    rgb = np.where(rv[..., None], mix(col(250, 215, 130), col(110, 70, 25), d / 2.6), rgb)
        # светящиеся руны (фиолетово-огненные)
        if w > 40 and h > 24 and face in ("north", "south", "east", "west"):
            r = lava_veins(w, h, rng, 22, 0.1)
            mask = (yy > 11) & (yy < h - 11) & (xx > 8) & (xx < w - 8)
            mask &= (np.abs(xx - w / 2) < w * 0.32)
            rg = np.clip(r * mask * 1.4, 0, 1) * (fbm(w, h, 30, rng) > 0.5)
            rgb = mix(rgb, mix(col(170, 40, 255), col(255, 170, 240), rg), rg)
            glow = np.maximum(glow, rg * 0.9)
    elif mat == "horn":
        t = yy / max(1, h - 1)
        streak = vnoise(w, h, 2, rng) * 0.5 + fbm(w, h, 10, rng) * 0.5
        rgb = mix(col(196, 180, 150), col(34, 24, 22), t ** 1.1 * 0.95)
        rgb = rgb * (0.82 + streak[..., None] * 0.3)
        rings = (np.sin(yy / max(3.0, h / 7) * math.pi * 2) > 0.82)
        rgb = np.where(rings[..., None], rgb * 0.7, rgb)
        if face in ("east", "west", "north", "south"):
            rgb = mix(rgb, col(255, 250, 235), np.clip(1 - np.abs(xx - w * 0.3) / (w * 0.12 + 0.5), 0, 1) * 0.35)
    elif mat == "claw":
        t = yy / max(1, h - 1)
        n = fbm(w, h, 8, rng)
        rgb = mix(col(30, 22, 34), col(8, 6, 10), t * 0.6 + n * 0.3)
        spec = np.clip(1 - np.abs(xx - w * 0.32) / (w * 0.16 + 0.6), 0, 1)
        rgb = mix(rgb, col(190, 150, 230), spec * 0.55)  # обсидиановый блик
        crack = lava_veins(w, h, rng, 6, 0.12) * t
        heat = np.clip((t - 0.62) / 0.38, 0, 1) ** 1.5  # к концу когтя раскаляется
        gg = np.clip(np.maximum(crack * 0.8, heat), 0, 1)
        rgb = mix(rgb, mix(LAVA_DARK, LAVA_MID, gg * 1.5), gg)
        glow = gg * 0.85
    elif mat == "tip":
        t = yy / max(1, h - 1)
        rgb = mix(mix(col(40, 14, 12), LAVA_DARK, t * 2), mix(LAVA_MID, LAVA_HOT, t * 2 - 1), np.clip(t * 1.6 - 0.4, 0, 1))
        rgb = mix(rgb, col(255, 230, 190), np.clip(1 - np.abs(xx - w * 0.35) / (w * 0.2 + 0.5), 0, 1) * 0.35 * t)
        glow = np.clip(t * 1.3 - 0.1, 0, 1)
        return finish(rgb, glow, face, w, h, ao=False)
    elif mat == "cloth":
        fib = vnoise(w, h, 2, rng) * 0.3 + fbm(w, h, 14, rng) * 0.7
        fib = fib * (0.85 + 0.15 * np.sin(xx * 1.7))
        rgb = mix(col(46, 6, 10), col(120, 18, 22), fib)
        t = yy / max(1, h - 1)
        burn = np.clip((t - 0.72 - fbm(w, h, 8, rng) * 0.2) / 0.12, 0, 1)
        rgb = mix(rgb, col(20, 10, 10), burn)
        ember = np.clip(burn * (1 - burn) * 4 * (vnoise(w, h, 3, rng) > 0.55), 0, 1)
        rgb = mix(rgb, LAVA_MID, ember)
        glow = ember * 0.9
        # золотая вышивка
        if w > 30 and h > 20:
            emb = (np.abs((yy - h * 0.2)) < 1.2) | (np.abs((yy - h * 0.26)) < 0.7)
            rgb = np.where((emb & (xx > 3) & (xx < w - 3))[..., None], col(200, 150, 70), rgb)
    elif mat == "eyes":
        rgb = np.broadcast_to(col(18, 6, 8), (h, w, 3)).copy()
        if face == "north":
            for cx in (w * 0.24, w * 0.76):
                d = np.sqrt(((xx - cx) / (w * 0.16)) ** 2 + ((yy - h / 2) / (h * 0.62)) ** 2)
                e = np.clip(1 - d, 0, 1)
                pupil = np.clip(1 - np.abs(xx - cx) / 1.4, 0, 1) * (d < 0.85)
                c = mix(mix(LAVA_DARK, LAVA_MID, e * 2), LAVA_HOT, e * 2 - 0.8)
                c = mix(c, col(40, 0, 0), pupil * 0.9)
                rgb = mix(rgb, c, np.clip(e * 3, 0, 1))
                glow = np.maximum(glow, np.clip(e * 3, 0, 1) * (1 - pupil * 0.7))
    elif mat == "core":
        cx, cy = w / 2, h / 2
        d = np.sqrt(((xx - cx) / (w / 2)) ** 2 + ((yy - cy) / (h / 2)) ** 2)
        ang = np.arctan2(yy - cy, xx - cx)
        swirl = 0.5 + 0.5 * np.sin(ang * 3 + d * 9 + fbm(w, h, 8, rng) * 4)
        e = np.clip(1 - d, 0, 1)
        rgb = mix(mix(LAVA_DARK, LAVA_MID, e * 1.6 + swirl * 0.3), LAVA_HOT, e * 2.2 - 1.0)
        glow = np.clip(e * 2.2 + 0.25, 0, 1)
        return finish(rgb, glow, face, w, h, ao=False)
    else:
        rgb = np.broadcast_to(col(90, 30, 30), (h, w, 3)).copy()
    return finish(rgb, glow, face, w, h)


atlas = Image.new("RGBA", (W, W), (0, 0, 0, 255))
cur = [0, 0, 0]


def place(im):
    w, h = im.size
    if cur[0] + w > W:
        cur[0], cur[1], cur[2] = 0, cur[1] + cur[2] + 1, 0
    assert cur[1] + h <= W, "атлас переполнен"
    at = (cur[0], cur[1])
    atlas.paste(im, at)
    cur[0] += w + 1
    cur[2] = max(cur[2], h)
    return at


cache = {}
for b in g["bones"]:
    for c in b.get("cubes", []):
        mat = c["mat"]
        w, h, d = c["size"]
        uv = {}
        for face, (a, bb) in (("north", (w, h)), ("south", (w, h)), ("east", (d, h)), ("west", (d, h)), ("up", (w, d)), ("down", (w, d))):
            pw, ph = max(2, round(a * S)), max(2, round(bb * S))
            x, y = place(paint(mat, pw, ph, face, nrng))
            uv[face] = {"uv": [x, y], "uv_size": [pw, ph]}
        c["uv"] = uv
        c.pop("mirror", None)

g["description"]["texture_width"] = g["description"]["texture_height"] = W
used_h = cur[1] + cur[2] + 1
atlas.save(TEX, optimize=True)

# =====================================================================================
#  АНИМАЦИИ
# =====================================================================================
anim = load(ANI)
A = anim["animations"]
P = "animation.ruppim_boss."
Z = (0, 0, 0)


def K(*frames):
    return {f"{t:.2f}": {"post": [float(v) for v in val], "lerp_mode": "catmullrom"} for t, val in sorted(frames)}


def R(*frames):
    return {"rotation": K(*frames)}


def RP(rot, pos):
    return {"rotation": K(*rot), "position": K(*pos)}


def anim_obj(length, bones_, loop=False):
    a = {"animation_length": float(length), "override_previous_animation": True, "bones": bones_}
    if loop:
        a["loop"] = True
    return a


def x_(*fr):
    return [(t, (v, 0, 0)) for t, v in fr]


def legs_pose(side, fr):
    """fr: [(t, бедро, голень)] -> leg/shin/foot (стопа компенсирует наклон)"""
    return {
        "leg_" + side: R(*[(t, (a, 0, 0)) for t, a, b in fr]),
        "shin_" + side: R(*[(t, (b, 0, 0)) for t, a, b in fr]),
        "foot_" + side: R(*[(t, (-(a + b) * 0.7, 0, 0)) for t, a, b in fr]),
    }


def mirror(bs):
    out = {}
    for n, chs in bs.items():
        m = n[:-2] + ("_l" if n.endswith("_r") else "_r") if n[-2:] in ("_l", "_r") else n
        nd = {}
        for ch, frames in chs.items():
            nf = {}
            for t, k in frames.items():
                x, y, z = k["post"]
                nf[t] = {"post": [x, -y, -z] if ch == "rotation" else [-x, y, z], "lerp_mode": k["lerp_mode"]}
            nd[ch] = nf
        out[m] = nd
    return out


# ---------- claw_swipe: широкий горизонтальный разрез правой лапой (удар 0.55)
L = 1.1
swipe = {
    "root": {"position": K((0, Z), (.3, (0, -1, 1.5)), (.55, (0, -1.5, -3.5)), (.75, (0, -1, -3)), (L, Z))},
    "hips": R((0, Z), (.3, (4, 14, 0)), (.55, (6, -16, 0)), (.75, (4, -18, 0)), (L, Z)),
    "body": R((0, Z), (.3, (-6, 34, 5)), (.5, (12, -26, -4)), (.62, (16, -38, -6)), (.8, (12, -30, -4)), (L, Z)),
    "head": R((0, Z), (.3, (-8, -22, 0)), (.5, (6, 18, 0)), (.62, (10, 24, 0)), (L, Z)),
    "jaw": R((0, Z), (.3, (12, 0, 0)), (.5, (34, 0, 0)), (.8, (18, 0, 0)), (L, Z)),
    "arm_r": R((0, Z), (.3, (-95, 72, 62)), (.45, (-92, 20, 40)), (.55, (-80, -50, 8)), (.65, (-58, -78, -12)), (.85, (-22, -32, -6)), (L, Z)),
    "forearm_r": R(*x_((0, 0), (.3, -32), (.55, -8), (.85, -16), (L, 0))),
    "hand_r": R((0, Z), (.3, (-24, 0, 32)), (.55, (14, 0, -26)), (.85, (6, 0, -8)), (L, Z)),
    "arm_l": R((0, Z), (.3, (-34, -20, -28)), (.55, (14, 12, -16)), (L, Z)),
    "forearm_l": R(*x_((0, 0), (.3, -40), (.55, -20), (L, 0))),
    "tail1": R((0, Z), (.3, (-6, -26, 0)), (.55, (4, 30, 0)), (.8, (2, 18, 0)), (L, Z)),
    "tail2": R((0, Z), (.38, (0, -20, 0)), (.65, (0, 26, 0)), (.9, (0, 10, 0)), (L, Z)),
    "tail3": R((0, Z), (.45, (0, -18, 0)), (.75, (0, 24, 0)), (L, Z)),
}
swipe.update(legs_pose("l", [(0, 0, 0), (.3, 6, 6), (.55, -22, 26), (.8, -18, 22), (L, 0, 0)]))
swipe.update(legs_pose("r", [(0, 0, 0), (.3, -4, 10), (.55, 10, 8), (L, 0, 0)]))
A[P + "claw_swipe"] = anim_obj(L, swipe)
A[P + "claw_swipe_l"] = anim_obj(L, mirror(swipe))

# ---------- cross_slash: обе лапы над головой и крест-накрест вниз (удар 0.7)
L = 1.4
cross = {
    "root": {"position": K((0, Z), (.45, (0, 1.2, 2.5)), (.7, (0, -2.5, -3.5)), (.95, (0, -2.2, -3)), (L, Z))},
    "hips": R(*x_((0, 0), (.45, -10), (.7, 16), (.95, 14), (L, 0))),
    "body": R(*x_((0, 0), (.45, -24), (.62, 10), (.72, 30), (.95, 26), (L, 0))),
    "head": R(*x_((0, 0), (.45, -26), (.7, 16), (.95, 10), (L, 0))),
    "jaw": R(*x_((0, 0), (.3, 10), (.45, 38), (.7, 14), (1.0, 20), (L, 0))),
    "arm_r": R((0, Z), (.45, (-165, 34, 42)), (.62, (-110, -10, 10)), (.72, (-42, -48, -22)), (.95, (-28, -40, -16)), (L, Z)),
    "forearm_r": R(*x_((0, 0), (.45, -44), (.7, -4), (.95, -12), (L, 0))),
    "hand_r": R((0, Z), (.45, (-34, 0, 10)), (.72, (24, 0, -14)), (L, Z)),
    "tail1": R(*x_((0, 0), (.45, -22), (.72, 18), (1.0, 8), (L, 0))),
    "tail2": R(*x_((0, 0), (.5, -14), (.8, 20), (L, 0))),
    "tail3": R(*x_((0, 0), (.55, -12), (.85, 24), (L, 0))),
}
for k, v in mirror({k: v for k, v in cross.items() if k.endswith("_r")}).items():
    cross[k] = v
for s_ in ("l", "r"):
    cross.update(legs_pose(s_, [(0, 0, 0), (.45, 4, 4), (.72, -24, 40), (1.0, -20, 34), (L, 0, 0)]))
A[P + "cross_slash"] = anim_obj(L, cross)

# ---------- pounce (наброс): присед, прыжок, приземление обеими лапами на цель, рвёт (удары 1.05, 1.25, 1.45)
L = 1.85
pounce = {
    "root": {"position": K((0, Z), (.4, (0, -5, 1.5)), (.55, (0, 7, -2)), (.8, (0, 14, -4)), (.98, (0, 3, -3)), (1.05, (0, -4.5, -1.5)),
                           (1.25, (0, -3.8, -1)), (1.45, (0, -4, -1)), (1.6, (0, -3, -0.5)), (L, Z))},
    "hips": R(*x_((0, 0), (.4, 26), (.6, -14), (.9, -10), (1.05, 36), (1.45, 32), (1.65, 14), (L, 0))),
    "body": R((0, Z), (.4, (30, 0, 0)), (.6, (-24, 0, 0)), (.9, (-16, 0, 0)), (1.05, (40, 0, 0)), (1.25, (38, 10, 4)), (1.45, (38, -10, -4)), (1.65, (18, 0, 0)), (L, Z)),
    "head": R((0, Z), (.4, (-12, 0, 0)), (.6, (-22, 0, 0)), (1.05, (6, 0, 0)), (1.25, (10, 14, 0)), (1.45, (10, -14, 0)), (L, Z)),
    "jaw": R(*x_((0, 0), (.4, 16), (.6, 42), (.9, 42), (1.05, 26), (1.25, 36), (1.45, 30), (1.65, 12), (L, 0))),
    "arm_r": R((0, Z), (.4, (40, 0, 26)), (.6, (-172, 12, 30)), (.9, (-152, 0, 24)), (1.05, (-74, -14, 10)), (1.18, (-60, -10, 8)),
               (1.25, (-98, -12, 16)), (1.38, (-62, -14, 6)), (1.45, (-72, -18, 6)), (1.65, (-30, -8, 4)), (L, Z)),
    "forearm_r": R(*x_((0, 0), (.4, -62), (.6, -20), (1.05, -8), (1.25, -42), (1.45, -10), (L, 0))),
    "hand_r": R((0, Z), (.6, (-32, 0, 8)), (1.05, (32, 0, -4)), (1.25, (-10, 0, 0)), (1.45, (30, 0, 0)), (L, Z)),
    "arm_l": R((0, Z), (.4, (40, 0, -26)), (.6, (-172, -12, -30)), (.9, (-152, 0, -24)), (1.05, (-74, 14, -10)), (1.15, (-96, 12, -16)),
               (1.25, (-64, 14, -6)), (1.35, (-100, 10, -16)), (1.45, (-66, 16, -6)), (1.65, (-30, 8, -4)), (L, Z)),
    "forearm_l": R(*x_((0, 0), (.4, -62), (.6, -20), (1.05, -8), (1.15, -40), (1.25, -8), (1.35, -42), (1.45, -10), (L, 0))),
    "hand_l": R((0, Z), (.6, (-32, 0, -8)), (1.05, (32, 0, 4)), (1.35, (-10, 0, 0)), (L, Z)),
    "tail1": R((0, Z), (.4, (-24, 0, 0)), (.6, (22, 0, 0)), (.9, (16, 0, 0)), (1.05, (-18, 0, 0)), (1.25, (-10, 22, 0)), (1.45, (-10, -22, 0)), (L, Z)),
    "tail2": R((0, Z), (.45, (-16, 0, 0)), (.7, (20, 0, 0)), (1.1, (-14, 0, 0)), (1.3, (0, 24, 0)), (1.5, (0, -24, 0)), (L, Z)),
    "tail3": R((0, Z), (.5, (-14, 0, 0)), (.75, (24, 0, 0)), (1.15, (-10, 0, 0)), (1.35, (0, 28, 0)), (1.55, (0, -28, 0)), (L, Z)),
}
for s_ in ("l", "r"):
    pounce.update(legs_pose(s_, [(0, 0, 0), (.4, -36, 62), (.55, 22, 6), (.9, -42, 72), (1.05, -32, 54), (1.45, -30, 50), (1.65, -12, 20), (L, 0, 0)]))
A[P + "pounce"] = anim_obj(L, pounce)

# ---------- frenzy (неистовство когтей): 6 разрезов попеременно + добивающий удар обеими (удары .35 .6 .85 1.1 1.35 1.6, 2.05)
L = 2.6
hits = [.35, .6, .85, 1.1, 1.35, 1.6]
arm = {"r": [(0, Z)], "l": [(0, Z)]}
fore = {"r": [(0, (0, 0, 0))], "l": [(0, (0, 0, 0))]}
bodyk, headk, hipk = [(0, Z)], [(0, Z)], [(0, Z)]
for i, t in enumerate(hits):
    s_ = "r" if i % 2 == 0 else "l"
    sg = 1 if s_ == "r" else -1
    arm[s_] += [(round(t - .17, 2), (-118, 58 * sg, 50 * sg)), (t, (-72, -56 * sg, -6 * sg)), (round(t + .07, 2), (-52, -62 * sg, -12 * sg))]
    fore[s_] += [(round(t - .17, 2), (-48, 0, 0)), (t, (-6, 0, 0))]
    bodyk += [(round(t - .12, 2), (6, 26 * sg, 3 * sg)), (t, (16, -26 * sg, -4 * sg))]
    headk += [(t, (8, 16 * sg, 6 * sg))]
    hipk += [(t, (6, -10 * sg, 0))]
arm["r"] += [(1.85, (-168, 22, 30)), (2.05, (-46, -22, -10)), (2.25, (-38, -18, -8)), (L, Z)]
arm["l"] += [(1.85, (-168, -22, -30)), (2.05, (-46, 22, 10)), (2.25, (-38, 18, 8)), (L, Z)]
for s_ in "rl":
    fore[s_] += [(1.85, (-40, 0, 0)), (2.05, (-4, 0, 0)), (L, (0, 0, 0))]
bodyk += [(1.85, (-26, 0, 0)), (2.05, (36, 0, 0)), (2.3, (30, 0, 0)), (L, Z)]
headk += [(1.85, (-28, 0, 0)), (2.05, (18, 0, 0)), (L, Z)]
hipk += [(1.85, (-8, 0, 0)), (2.05, (18, 0, 0)), (L, Z)]
frenzy = {
    "root": {"position": K((0, Z), (1.85, (0, 1.5, 1)), (2.05, (0, -3, -2.5)), (2.3, (0, -2.6, -2)), (L, Z))},
    "hips": R(*hipk), "body": R(*bodyk), "head": R(*headk),
    "jaw": R(*x_((0, 0), (.2, 30), (.9, 38), (1.6, 34), (1.85, 44), (2.05, 18), (L, 0))),
    "arm_r": R(*arm["r"]), "arm_l": R(*arm["l"]),
    "forearm_r": R(*fore["r"]), "forearm_l": R(*fore["l"]),
    "hand_r": R((0, Z), (.35, (20, 0, -20)), (.85, (20, 0, -20)), (1.35, (20, 0, -20)), (2.05, (28, 0, 0)), (L, Z)),
    "hand_l": R((0, Z), (.6, (20, 0, 20)), (1.1, (20, 0, 20)), (1.6, (20, 0, 20)), (2.05, (28, 0, 0)), (L, Z)),
    "tail1": R(*[(t, (0, (24 if i % 2 else -24), 0)) for i, t in enumerate([0] + hits)] + [(2.05, (16, 0, 0)), (L, Z)]),
    "tail2": R(*[(round(t + .06, 2), (0, (22 if i % 2 else -22), 0)) for i, t in enumerate(hits)] + [(0, Z), (2.1, (18, 0, 0)), (L, Z)]),
    "tail3": R(*[(round(t + .1, 2), (0, (26 if i % 2 else -26), 0)) for i, t in enumerate(hits)] + [(0, Z), (2.15, (22, 0, 0)), (L, Z)]),
}
for s_, ph in (("l", 0), ("r", 1)):
    fr = [(0, 0, 0)]
    for i, t in enumerate(hits):
        fr.append((t, -16 if i % 2 == ph else 6, 20 if i % 2 == ph else 6))
    fr += [(2.05, -26, 44), (2.3, -22, 38), (L, 0, 0)]
    frenzy.update(legs_pose(s_, fr))
A[P + "frenzy"] = anim_obj(L, frenzy)

# ---------- rake (разрыв земли): втыкает когти в землю и рвёт на себя - огненная волна вперёд (удар 0.9)
L = 1.7
rake = {
    "root": {"position": K((0, Z), (.45, (0, -3.5, -1.5)), (.9, (0, -2, 1.5)), (1.2, (0, -1, 1)), (L, Z))},
    "hips": R(*x_((0, 0), (.45, 24), (.9, 10), (1.2, 6), (L, 0))),
    "body": R((0, Z), (.3, (-14, 18, 0)), (.5, (48, -8, 0)), (.9, (8, 22, 6)), (1.2, (4, 16, 4)), (L, Z)),
    "head": R((0, Z), (.3, (-16, -10, 0)), (.5, (10, 6, 0)), (.9, (-24, -12, 0)), (1.2, (-10, -6, 0)), (L, Z)),
    "jaw": R(*x_((0, 0), (.3, 30), (.5, 12), (.9, 46), (1.2, 30), (L, 0))),
    "arm_r": R((0, Z), (.3, (-150, 20, 30)), (.5, (-62, -4, 6)), (.62, (-50, 0, 4)), (.9, (34, 12, 30)), (1.2, (24, 8, 22)), (L, Z)),
    "forearm_r": R(*x_((0, 0), (.3, -40), (.5, -2), (.9, -30), (L, 0))),
    "hand_r": R((0, Z), (.5, (34, 0, 0)), (.62, (40, 0, 0)), (.9, (-20, 0, 0)), (L, Z)),
    "arm_l": R((0, Z), (.3, (-30, 0, -30)), (.5, (-50, 0, -14)), (.9, (-20, -6, -40)), (L, Z)),
    "forearm_l": R(*x_((0, 0), (.5, -36), (.9, -50), (L, 0))),
    "tail1": R((0, Z), (.45, (-18, 0, 0)), (.9, (20, -24, 0)), (1.2, (10, -14, 0)), (L, Z)),
    "tail2": R((0, Z), (.5, (-10, 0, 0)), (.95, (16, -22, 0)), (L, Z)),
    "tail3": R((0, Z), (.55, (-8, 0, 0)), (1.0, (20, -26, 0)), (L, Z)),
}
rake.update(legs_pose("r", [(0, 0, 0), (.45, -36, 58), (.9, -26, 40), (L, 0, 0)]))
rake.update(legs_pose("l", [(0, 0, 0), (.45, 14, 24), (.9, 10, 16), (L, 0, 0)]))
A[P + "rake"] = anim_obj(L, rake)

# ---------- sharpen: точит когти друг о друга (искры) - пока цели нет рядом
L = 2.4
sharp = {
    "body": R(*x_((0, 0), (.4, 10), (2.0, 10), (L, 0))),
    "head": R((0, Z), (.4, (16, 0, 0)), (1.0, (20, 8, 0)), (1.6, (18, -6, 0)), (2.0, (14, 0, 0)), (L, Z)),
    "jaw": R(*x_((0, 0), (.4, 6), (1.2, 10), (2.0, 4), (L, 0))),
    "tail1": R((0, Z), (.6, (6, 14, 0)), (1.3, (6, -14, 0)), (2.0, (6, 10, 0)), (L, Z)),
}
ar, al = [(0, Z)], [(0, Z)]
for i, t in enumerate([.5, .75, 1.0, 1.25, 1.5, 1.75]):
    o = 8 if i % 2 else -8
    ar.append((t, (-62 + o, -42, -14)))
    al.append((t, (-62 - o, 42, 14)))
ar += [(2.0, (-50, -30, -10)), (L, Z)]
al += [(2.0, (-50, 30, 10)), (L, Z)]
sharp["arm_r"], sharp["arm_l"] = R(*ar), R(*al)
sharp["forearm_r"] = R(*x_((0, 0), (.5, -52), (2.0, -48), (L, 0)))
sharp["forearm_l"] = R(*x_((0, 0), (.5, -52), (2.0, -48), (L, 0)))
sharp["hand_r"] = R((0, Z), (.5, (0, -20, 0)), (2.0, (0, -20, 0)), (L, Z))
sharp["hand_l"] = R((0, Z), (.5, (0, 20, 0)), (2.0, (0, 20, 0)), (L, Z))
A[P + "sharpen"] = anim_obj(L, sharp)

# ---------- tail: всегда, поверх всего (не override): живой хвост, быстрее при ходьбе и в ярости
sp = "math.min(query.modified_move_speed*1.8,1.0)"
A[P + "tail"] = {"loop": True, "bones": {
    "tail1": {"rotation": [f"-4+math.sin(query.life_time*80)*3", f"math.sin(query.life_time*(70+{sp}*160))*(8+{sp}*8)", "0"]},
    "tail2": {"rotation": [f"math.sin(query.life_time*80-40)*4", f"math.sin(query.life_time*(70+{sp}*160)-50)*(10+{sp}*8)", "0"]},
    "tail3": {"rotation": [f"6+math.sin(query.life_time*80-80)*5", f"math.sin(query.life_time*(70+{sp}*160)-100)*(14+{sp}*10)", "0"]},
}}

# ---------- доработка старых анимаций: хвост в смерти/ярости/появлении, когти растопырены в ярости
def add_bones(name, extra):
    a = A.get(P + name)
    if a:
        a["bones"].update(extra)


add_bones("death", {"tail1": R(*x_((0, 0), (1.0, 10), (2.28, 30), (2.8, 26))), "tail2": R(*x_((0, 0), (1.2, 10), (2.3, 26), (2.8, 22))),
                    "tail3": R(*x_((0, 0), (1.4, 10), (2.35, 24), (2.8, 20)))})
add_bones("rage", {"tail1": R((0, Z), (.6, (-30, 0, 0)), (1.5, (-20, 30, 0)), (1.8, (-20, -30, 0)), (2.4, Z)),
                   "tail2": R((0, Z), (.7, (-20, 0, 0)), (1.6, (0, 30, 0)), (1.9, (0, -30, 0)), (2.4, Z)),
                   "tail3": R((0, Z), (.8, (-20, 0, 0)), (1.7, (0, 34, 0)), (2.0, (0, -34, 0)), (2.4, Z)),
                   "hand_r": R((0, Z), (.8, (-30, 0, 20)), (2.0, (-30, 0, 20)), (2.4, Z)),
                   "hand_l": R((0, Z), (.8, (-30, 0, -20)), (2.0, (-30, 0, -20)), (2.4, Z))})
rl = A.get(P + "rage_loop")
if rl:
    rl["bones"]["hand_r"] = {"rotation": ["-26+math.sin(query.anim_time*1800)*8", "0", "18"]}
    rl["bones"]["hand_l"] = {"rotation": ["-26+math.sin(query.anim_time*1800+90)*8", "0", "-18"]}
add_bones("spawn", {"tail1": R((0, Z), (1.0, (-30, 0, 0)), (1.72, (-10, 30, 0)), (2.12, (10, -20, 0)), (2.8, Z))})
add_bones("taunt", {"tail1": R((0, Z), (.5, (-20, 24, 0)), (1.0, (-20, -24, 0)), (1.5, (-10, 16, 0)), (1.8, Z))})

save(ANI, anim)

# =====================================================================================
#  СУЩНОСТЬ, МАНИФЕСТ, СБОРКА
# =====================================================================================
ent = load(ENT)
desc = ent["minecraft:client_entity"]["description"]
desc["materials"] = {"default": "entity_emissive_alpha"}
for n in ("claw_swipe", "claw_swipe_l", "cross_slash", "pounce", "frenzy", "rake", "sharpen", "tail"):
    desc["animations"][n] = P + n
if "tail" not in desc["scripts"]["animate"]:
    desc["scripts"]["animate"].append("tail")
save(ENT, ent)

for b in g["bones"]:
    for c in b.get("cubes", []):
        c.pop("mat", None)
save(GEO, geo)
# пометки v6 нужны для повторного запуска - храним отдельно не надо: v6 оставляем в кубе (Bedrock игнорирует лишние поля)

man = load(os.path.join(PACK, "manifest.json"))
man["header"]["version"] = VERSION
for m in man["modules"]:
    m["version"] = VERSION
save(os.path.join(PACK, "manifest.json"), man)

with zipfile.ZipFile(os.path.join(ROOT, "RuppimBoss.mcpack"), "w", zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(PACK):
        for fn in sorted(files):
            full = os.path.join(base, fn)
            z.write(full, os.path.relpath(full, PACK))
print("ok: атлас занят до y =", used_h, "из", W)

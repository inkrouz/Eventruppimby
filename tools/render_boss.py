#!/usr/bin/env python3
"""Простой софт-рендер модели RuppimBoss для превью (поза из анимации в момент t).
python3 tools/render_boss.py out.png [анимация] [время] [угол_камеры]"""
import json, math, os, sys
import numpy as np
from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
PACK = os.path.join(ROOT, "resourcepack", "RuppimBoss")
geo = json.load(open(os.path.join(PACK, "models/entity/ruppim_boss.geo.json")))["minecraft:geometry"][0]
anims = json.load(open(os.path.join(PACK, "animations/ruppim_boss.animation.json")))["animations"]
tex = np.asarray(Image.open(os.path.join(PACK, "textures/entity/ruppim_boss.png")).convert("RGBA"), np.float32)
TW = geo["description"]["texture_width"]


def rotm(r):
    x, y, z = [math.radians(v) for v in r]
    rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return rz @ ry @ rx


def sample(ch, t):
    keys = sorted((float(k), v["post"] if isinstance(v, dict) else v) for k, v in ch.items())
    if t <= keys[0][0]: return keys[0][1]
    if t >= keys[-1][0]: return keys[-1][1]
    for (t0, a), (t1, b) in zip(keys, keys[1:]):
        if t0 <= t <= t1:
            f = (t - t0) / max(1e-6, t1 - t0)
            f = f * f * (3 - 2 * f)
            return [a[i] + (b[i] - a[i]) * f for i in range(3)]


def pose(name, t):
    out = {}
    if not name: return out
    a = anims["animation.ruppim_boss." + name]
    for bn, chs in a["bones"].items():
        d = {}
        for ch, v in chs.items():
            if isinstance(v, dict): d[ch] = sample(v, t)
        out[bn] = d
    return out


def render(path, name=None, t=0.0, yaw=35, size=700):
    P = pose(name, t)
    bones = {b["name"]: b for b in geo["bones"]}
    cache = {}

    def mat(bn):
        if bn in cache: return cache[bn]
        b = bones[bn]
        piv = np.array(b.get("pivot", [0, 0, 0]), float)
        r = np.array(b.get("rotation", [0, 0, 0]), float) + np.array(P.get(bn, {}).get("rotation", [0, 0, 0]))
        # bedrock: x и y вращения инвертированы относительно правой системы
        R = rotm([-r[0], -r[1], r[2]])
        pos = np.array(P.get(bn, {}).get("position", [0, 0, 0]), float)
        pos[0] = -pos[0]
        M = np.eye(4); M[:3, :3] = R; M[:3, 3] = piv - R @ piv + pos
        if b.get("parent"): M = mat(b["parent"]) @ M
        cache[bn] = M
        return M

    cy = math.radians(yaw)
    cam = np.array([[math.cos(cy), 0, -math.sin(cy)], [0, 1, 0], [math.sin(cy), 0, math.cos(cy)]])
    sc = size / 75
    img = np.zeros((size, size, 3), np.float32) + [38, 34, 46]
    zb = np.full((size, size), -1e9)
    for b in geo["bones"]:
        M = mat(b["name"])
        for c in b.get("cubes", []):
            o, s = np.array(c["origin"], float), np.array(c["size"], float)
            x0, y0, z0 = o; x1, y1, z1 = o + s
            # bedrock: модель зеркалится по x
            corners = {}
            faces = {"north": [(x1, y1, z0), (x0, y1, z0), (x0, y0, z0), (x1, y0, z0)],
                     "south": [(x0, y1, z1), (x1, y1, z1), (x1, y0, z1), (x0, y0, z1)],
                     "east": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z1), (x0, y0, z0)],
                     "west": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z0), (x1, y0, z1)],
                     "up": [(x1, y1, z1), (x0, y1, z1), (x0, y1, z0), (x1, y1, z0)],
                     "down": [(x1, y0, z0), (x0, y0, z0), (x0, y0, z1), (x1, y0, z1)]}
            CR = np.eye(4)
            if "rotation" in c:
                piv = np.array(c["pivot"], float); r = c["rotation"]
                R = rotm([-r[0], -r[1], r[2]]); CR[:3, :3] = R; CR[:3, 3] = piv - R @ piv
            T = M @ CR
            for fn, pts in faces.items():
                uv = c["uv"].get(fn)
                if not uv: continue
                P3 = [(T @ np.array([*p, 1.0]))[:3] for p in pts]
                P3 = [np.array([-p[0], p[1], p[2]]) for p in P3]
                V = [cam @ p for p in P3]
                n = np.cross(V[1] - V[0], V[2] - V[0])
                if n[2] <= 0: continue
                light = 0.55 + 0.45 * max(0, np.dot(n / (np.linalg.norm(n) + 1e-9), [0.3, 0.8, 0.5]))
                S2 = [(size / 2 + v[0] * sc, size * 0.93 - v[1] * sc, v[2]) for v in V]
                u0, v0 = uv["uv"]; uw, vh = uv["uv_size"]
                UV = [(u0 + uw, v0), (u0, v0), (u0, v0 + vh), (u0 + uw, v0 + vh)]
                if fn in ("up", "down"): UV = [(u0 + uw, v0 + vh), (u0, v0 + vh), (u0, v0), (u0 + uw, v0)]
                for tri in ((0, 1, 2), (0, 2, 3)):
                    a, b2, cc = [S2[i] for i in tri]; ua, ub, uc = [UV[i] for i in tri]
                    xs = [a[0], b2[0], cc[0]]; ys = [a[1], b2[1], cc[1]]
                    minx, maxx = max(0, int(min(xs))), min(size - 1, int(max(xs)) + 1)
                    miny, maxy = max(0, int(min(ys))), min(size - 1, int(max(ys)) + 1)
                    if minx > maxx or miny > maxy: continue
                    gx, gy = np.meshgrid(np.arange(minx, maxx + 1) + .5, np.arange(miny, maxy + 1) + .5)
                    den = (b2[1] - cc[1]) * (a[0] - cc[0]) + (cc[0] - b2[0]) * (a[1] - cc[1])
                    if abs(den) < 1e-9: continue
                    l1 = ((b2[1] - cc[1]) * (gx - cc[0]) + (cc[0] - b2[0]) * (gy - cc[1])) / den
                    l2 = ((cc[1] - a[1]) * (gx - cc[0]) + (a[0] - cc[0]) * (gy - cc[1])) / den
                    l3 = 1 - l1 - l2
                    m = (l1 >= 0) & (l2 >= 0) & (l3 >= 0)
                    if not m.any(): continue
                    z = l1 * a[2] + l2 * b2[2] + l3 * cc[2]
                    U = np.clip(l1 * ua[0] + l2 * ub[0] + l3 * uc[0], 0, TW - 1).astype(int)
                    Vv = np.clip(l1 * ua[1] + l2 * ub[1] + l3 * uc[1], 0, TW - 1).astype(int)
                    ys_, xs_ = np.nonzero(m)
                    py, px = ys_ + miny, xs_ + minx
                    zz = z[m]
                    ok = zz > zb[py, px]
                    py, px, zz = py[ok], px[ok], zz[ok]
                    tx = tex[Vv[m][ok], U[m][ok]]
                    glow = (255 - tx[:, 3]) / 215
                    colr = tx[:, :3] * (light * 0.75 * (1 - glow[:, None]) + glow[:, None] * 1.15)
                    zb[py, px] = zz
                    img[py, px] = np.clip(colr, 0, 255)
    Image.fromarray(img.astype(np.uint8)).save(path)


if __name__ == "__main__":
    out = sys.argv[1]
    nm = sys.argv[2] if len(sys.argv) > 2 and sys.argv[2] != "-" else None
    t = float(sys.argv[3]) if len(sys.argv) > 3 else 0
    yaw = float(sys.argv[4]) if len(sys.argv) > 4 else 35
    render(out, nm, t, yaw)

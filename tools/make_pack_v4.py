#!/usr/bin/env python3
"""RuppimBoss v4: свои звуки (синтез) + отдача при ударах. Запускать после make_pack_v3.py. Нужны numpy и ffmpeg."""
import json, os, subprocess, zipfile
import numpy as np

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
PACK = os.path.join(ROOT, "resourcepack", "RuppimBoss")
SR = 44100
rng = np.random.default_rng(7)


def T(d): return np.arange(int(SR * d)) / SR


def low(x, hz):
    f = np.fft.rfft(x)
    f /= 1 + (np.fft.rfftfreq(len(x), 1 / SR) / hz) ** 4
    return np.fft.irfft(f, len(x))


def noise(d, hz):
    x = low(rng.standard_normal(len(T(d))), hz)
    return x / np.abs(x).max()


def sweep(d, a, b):
    return np.sin(2 * np.pi * np.cumsum(np.linspace(a, b, len(T(d)))) / SR)


def env(d, attack, decay):
    t = T(d)
    return np.minimum(1, t / attack) * np.exp(-t * decay) * np.minimum(1, (d - t) / 0.03)


def growl(d, a, b, rough, decay, attack=0.04):
    t = T(d)
    f = np.linspace(a, b, len(t)) * (1 + 0.06 * noise(d, 25))
    ph = np.cumsum(f) / SR
    saw = low(2 * (ph % 1) - 1, 1400)
    x = saw * (0.65 + 0.35 * np.sin(2 * np.pi * rough * t)) + 0.45 * noise(d, 900)
    return np.tanh(2.2 * x) * env(d, attack, decay)


def boom(d, a, b, hz, decay):
    return (sweep(d, a, b) + 0.7 * noise(d, hz)) * env(d, 0.004, decay)


def hit(base):
    d = 0.4
    clang = sum(np.sin(2 * np.pi * base * m * T(d)) for m in (1, 2.76, 5.4)) * env(d, 0.002, 22)
    return boom(d, 150, 60, 2500, 16) + 0.25 * clang + 0.5 * growl(d, base / 2.5, base / 4, 30, 9)


SOUNDS = {
    "hurt": [hit(210), hit(250), hit(180)],
    "hurt_heavy": [boom(0.8, 120, 35, 1800, 7) + growl(0.8, 150, 70, 22, 4)],
    "swing": [noise(0.45, 1600) * np.sin(np.pi * T(0.45) / 0.45) ** 3],
    "slam": [boom(1.4, 95, 25, 600, 3.5)],
    "roar": [growl(1.6, 140, 75, 28, 1.2, 0.15)],
    "rage": [growl(2.2, 70, 170, 34, 0.6, 0.5)],
    "spawn": [growl(2.6, 40, 110, 14, 0.4, 1.4) + 0.5 * boom(2.6, 50, 30, 200, 0.8)],
    "stun": [growl(1.2, 120, 60, 9, 2)],
    "taunt": [growl(1.4, 110, 95, 6, 1.1)],
    "death": [growl(2.6, 130, 30, 17, 1.0)],
    "vanish": [boom(1.5, 400, 30, 3000, 3)],
}

os.makedirs(os.path.join(PACK, "sounds", "ruppim"), exist_ok=True)
defs = {}
for name, variants in SOUNDS.items():
    files = []
    for i, x in enumerate(variants):
        rel = f"sounds/ruppim/{name}{i + 1}"
        pcm = (x / np.abs(x).max() * 0.92 * 32767).astype("<i2").tobytes()
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-f", "s16le", "-ar", str(SR), "-ac", "1", "-i", "-",
                        "-c:a", "libvorbis", "-q:a", "4", os.path.join(PACK, rel + ".ogg")], input=pcm, check=True)
        files.append(rel)
    defs["ruppim.boss." + name] = {"category": "hostile", "max_distance": 48.0, "sounds": files}


def save(path, data):
    with open(os.path.join(PACK, path), "w", encoding="utf8") as f:
        json.dump(data, f, ensure_ascii=False, indent=1)


def load(path):
    with open(os.path.join(PACK, path), encoding="utf8") as f:
        return json.load(f)


save("sounds/sound_definitions.json", {"format_version": "1.14.0", "sound_definitions": defs})


def K(frames):
    return {t: {"post": [float(v) for v in val], "lerp_mode": "catmullrom"} for t, val in frames}


# отдача корнем модели: z > 0 - назад, x < 0 - отклон назад
anims = load("animations/ruppim_boss.animation.json")
for name, z, tilt, side in (("hurt_l", 5, -9, -5), ("hurt_r", 5, -9, 5), ("hurt_b", -5, 9, 0), ("hurt_heavy", 9, -14, 0)):
    length = anims["animations"]["animation.ruppim_boss." + name]["animation_length"]
    ts = [f"{length * k:.2f}" for k in (0, 0.12, 0.34, 0.6, 0.8, 1)]
    anims["animations"]["animation.ruppim_boss." + name]["bones"]["root"] = {
        "position": K(zip(ts, [(0, 0, 0), (0, 2, z), (0, 0.4, z * 0.7), (0, -0.5, -z * 0.12), (0, 0, z * 0.04), (0, 0, 0)])),
        "rotation": K(zip(ts, [(0, 0, 0), (tilt, 0, side), (tilt * 0.5, 0, side * 0.5), (-tilt * 0.25, 0, -side * 0.2), (tilt * 0.08, 0, 0), (0, 0, 0)])),
    }
save("animations/ruppim_boss.animation.json", anims)

man = load("manifest.json")
man["header"]["version"] = [1, 4, 0]
for m in man["modules"]: m["version"] = [1, 4, 0]
save("manifest.json", man)

with zipfile.ZipFile(os.path.join(ROOT, "RuppimBoss.mcpack"), "w", zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(PACK):
        for fn in sorted(files):
            full = os.path.join(base, fn)
            z.write(full, os.path.relpath(full, PACK))
print("ok")

#!/usr/bin/env python3
"""Собирает RuppimHud.mcpack из resourcepack/RuppimHud (ресурспак с табло ивентов в правом верхнем углу).
Текстуру плашки (textures/ui/ruppim_event_plate.png) рисует сам, без внешних библиотек.
Скругление углов - CORNER (в пикселях текстуры 16x16): 0 - прямые углы, 1 - едва заметное, 3 - как было раньше.
CORNER_ALPHA - насколько угловой пиксель остаётся виден (0 - срезан полностью, 0.5 - полупрозрачный, почти не скруглено)."""
import os, struct, zipfile, zlib

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK = os.path.join(ROOT, "resourcepack", "RuppimHud")
OUT = os.path.join(ROOT, "RuppimHud.mcpack")
PLATE = os.path.join(PACK, "textures", "ui", "ruppim_event_plate.png")

SIZE = 16
CORNER = 1
CORNER_ALPHA = 0.45
RGBA = (10, 10, 12, 115)


def corner_cut(x, y):
    """True, если пиксель срезан скруглением (по диагонали, как у старой плашки)"""
    dx = min(x, SIZE - 1 - x)
    dy = min(y, SIZE - 1 - y)
    return CORNER > 0 and dx + dy < CORNER


def make_plate():
    raw = bytearray()
    for y in range(SIZE):
        raw.append(0)
        for x in range(SIZE):
            if corner_cut(x, y):
                raw += bytes(RGBA[:3]) + bytes((round(RGBA[3] * CORNER_ALPHA),))
            else:
                raw += bytes(RGBA)

    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", SIZE, SIZE, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    os.makedirs(os.path.dirname(PLATE), exist_ok=True)
    with open(PLATE, "wb") as f:
        f.write(png)


make_plate()
with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(PACK):
        for f in sorted(files):
            full = os.path.join(base, f)
            z.write(full, os.path.relpath(full, PACK))
print("собрано:", OUT)

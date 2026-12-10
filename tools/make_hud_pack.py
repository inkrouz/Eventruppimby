#!/usr/bin/env python3
"""Собирает RuppimHud.mcpack из resourcepack/RuppimHud (ресурспак с табло ивентов в правом верхнем углу)."""
import os, zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
PACK = os.path.join(ROOT, "resourcepack", "RuppimHud")
OUT = os.path.join(ROOT, "RuppimHud.mcpack")

with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED) as z:
    for base, _, files in os.walk(PACK):
        for f in sorted(files):
            full = os.path.join(base, f)
            z.write(full, os.path.relpath(full, PACK))
print("собрано:", OUT)

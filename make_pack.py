import json, os, random, uuid, zipfile, io
from PIL import Image, ImageDraw
random.seed(7)
img = Image.new("RGBA", (128, 128))
px = img.load()
for x in range(128):
    for y in range(128):
        base = random.choice([(48,14,18),(60,18,22),(38,10,14),(72,24,24)])
        px[x, y] = base + (255,)
d = ImageDraw.Draw(img)
for _ in range(60):  # лавовые трещины
    x, y = random.randrange(128), random.randrange(96)
    for _ in range(random.randrange(5, 14)):
        d.point((x, y), (255, random.randrange(90, 190), 20, 255))
        x += random.choice([-1, 0, 1]); y += 1
d.rectangle((96, 96, 127, 111), fill=(222, 205, 170, 255))   # кость (рога)
d.rectangle((96, 112, 127, 127), fill=(255, 220, 60, 255))   # огонь (глаза, ядро)
def cube(o, s, uv, rot=None):
    c = {"origin": o, "size": s, "uv": uv}
    if rot: c["rotation"] = rot; c["pivot"] = o
    return c
def bone(n, p, cubes, parent="root"):
    return {"name": n, "parent": parent, "pivot": p, "cubes": cubes}
bones = [{"name": "root", "pivot": [0,0,0]},
  bone("body", [0,18,0], [cube([-9,26,-5],[18,16,10],[0,0]), cube([-6,18,-4],[12,8,8],[56,0]), cube([-2,31,-6],[4,5,1],[98,114])]),
  bone("head", [0,42,0], [cube([-6,42,-6],[12,11,11],[0,28]), cube([-4,47,-7],[3,2,1],[98,114]), cube([1,47,-7],[3,2,1],[98,114]),
       cube([-10,50,-2],[5,3,3],[98,98]), cube([-11,52,-2],[3,8,3],[100,98]), cube([5,50,-2],[5,3,3],[98,98]), cube([8,52,-2],[3,8,3],[100,98])], "body"),
  bone("arm_r", [-11,39,0], [cube([-16,24,-4],[7,18,8],[48,28]), cube([-17,12,-4],[8,12,9],[0,56]), cube([-17,39,-5],[9,6,10],[40,56])], "body"),
  bone("arm_l", [11,39,0], [cube([9,24,-4],[7,18,8],[48,28]), cube([9,12,-4],[8,12,9],[0,56]), cube([8,39,-5],[9,6,10],[40,56])], "body"),
  bone("leg_r", [-5,18,0], [cube([-8,0,-4],[6,18,7],[80,28])]),
  bone("leg_l", [5,18,0], [cube([2,0,-4],[6,18,7],[80,28])])]
P = "pack/"
def w(path, obj):
    os.makedirs(os.path.dirname(P+path), exist_ok=True)
    json.dump(obj, open(P+path, "w"), indent=1, ensure_ascii=False)
u = lambda n: str(uuid.uuid5(uuid.NAMESPACE_URL, "ruppimboss/"+n))
w("manifest.json", {"format_version": 2, "header": {"name": "RuppimBoss", "description": "Страж Распада", "uuid": u("h"), "version": [1,0,0], "min_engine_version": [1,19,0]},
  "modules": [{"type": "resources", "uuid": u("m"), "version": [1,0,0]}]})
w("models/entity/ruppim_boss.geo.json", {"format_version": "1.12.0", "minecraft:geometry": [{"description": {"identifier": "geometry.ruppim_boss",
  "texture_width": 128, "texture_height": 128, "visible_bounds_width": 5, "visible_bounds_height": 5, "visible_bounds_offset": [0,2,0]}, "bones": bones}]})
def anim(length, b, loop=False, **extra):
    a = {"animation_length": length, "bones": b, **extra}
    if loop: a["loop"] = True
    return a
def rot(**frames): return {"rotation": {k[1:].replace("_", "."): v for k, v in frames.items()}}
N = "animation.ruppim_boss."
A = {
 N+"idle": anim(3, {"body": {"position": {"0.0": [0,0,0], "1.5": [0,0.8,0], "3.0": [0,0,0]}}, "head": rot(t0_0=[0,-6,0], t1_5=[3,6,0], t3_0=[0,-6,0]),
      "arm_r": rot(t0_0=[0,0,4], t1_5=[0,0,9], t3_0=[0,0,4]), "arm_l": rot(t0_0=[0,0,-4], t1_5=[0,0,-9], t3_0=[0,0,-4])}, True),
 N+"walk": {"loop": True, "anim_time_update": "query.modified_distance_moved", "bones": {
      "leg_r": {"rotation": ["math.cos(query.anim_time*38)*32",0,0]}, "leg_l": {"rotation": ["-math.cos(query.anim_time*38)*32",0,0]},
      "arm_r": {"rotation": ["-math.cos(query.anim_time*38)*24",0,0]}, "arm_l": {"rotation": ["math.cos(query.anim_time*38)*24",0,0]},
      "body": {"rotation": [6,"math.sin(query.anim_time*38)*5",0]}}},
 N+"attack": anim(1.0, {"arm_r": rot(t0_0=[0,0,0], t0_35=[-165,-15,0], t0_5=[-30,15,0], t1_0=[0,0,0]), "body": rot(t0_0=[0,0,0], t0_35=[-8,-22,0], t0_5=[20,22,0], t1_0=[0,0,0])}),
 N+"slam": anim(1.6, {"arm_r": rot(t0_0=[0,0,0], t0_8=[-175,0,12], t1_0=[-35,0,0], t1_6=[0,0,0]), "arm_l": rot(t0_0=[0,0,0], t0_8=[-175,0,-12], t1_0=[-35,0,0], t1_6=[0,0,0]),
      "body": rot(t0_0=[0,0,0], t0_8=[-18,0,0], t1_0=[38,0,0], t1_6=[0,0,0]), "root": {"position": {"0.0": [0,0,0], "0.8": [0,7,0], "1.0": [0,-2,0], "1.6": [0,0,0]}}}),
 N+"roar": anim(1.8, {"head": rot(t0_0=[0,0,0], t0_6=[22,0,0], t1_0=[-40,0,0], t1_4=[-34,8,0], t1_8=[0,0,0]), "arm_r": rot(t0_0=[0,0,0], t1_0=[-20,0,70], t1_4=[-25,0,78], t1_8=[0,0,0]),
      "arm_l": rot(t0_0=[0,0,0], t1_0=[-20,0,-70], t1_4=[-25,0,-78], t1_8=[0,0,0]), "body": rot(t0_0=[0,0,0], t0_6=[16,0,0], t1_0=[-14,0,0], t1_8=[0,0,0])}),
 N+"death": anim(1.0, {"root": {"rotation": {"0.0": [0,0,0], "0.4": [-12,0,0], "1.0": [88,0,0]}}, "arm_r": rot(t0_0=[0,0,0], t1_0=[-120,0,40]), "arm_l": rot(t0_0=[0,0,0], t1_0=[-120,0,-40])}, loop=False, hold_on_last_frame=True) if False else
      {"animation_length": 1.0, "loop": "hold_on_last_frame", "bones": {"root": {"rotation": {"0.0": [0,0,0], "0.4": [-12,0,0], "1.0": [88,0,0]}}}},
}
w("animations/ruppim_boss.animation.json", {"format_version": "1.8.0", "animations": A})
w("entity/ruppim_boss.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {"identifier": "ruppim:nether_boss",
  "materials": {"default": "entity_alphatest"}, "textures": {"default": "textures/entity/ruppim_boss"}, "geometry": {"default": "geometry.ruppim_boss"},
  "render_controllers": ["controller.render.ruppim_boss"], "animations": {"idle": N+"idle", "walk": N+"walk"},
  "scripts": {"animate": ["idle", {"walk": "query.modified_move_speed"}]}}}})
w("render_controllers/ruppim_boss.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {"controller.render.ruppim_boss": {
  "geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"]}}})
os.makedirs(P+"textures/entity", exist_ok=True); img.save(P+"textures/entity/ruppim_boss.png")
with zipfile.ZipFile("RuppimBoss.mcpack", "w", zipfile.ZIP_DEFLATED) as z:
    for root, _, files in os.walk(P):
        for f in files: z.write(os.path.join(root, f), os.path.relpath(os.path.join(root, f), P))

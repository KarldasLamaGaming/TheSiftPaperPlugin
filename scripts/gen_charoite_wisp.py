#!/usr/bin/env python3
"""Draws the Charoite Wisp (our own mob for zone 3 of the temple brood spawners): model, texture, animations.

Since alpha.42o a crystal wasp: a dark charoite body with sculk light shining through its joints, big glowing eyes,
four beating wings, crystal spikes on the back, a curled tail with a charoite sting and four shards circling it. Writes
the GeckoLib-style files packgen turns into the display rig: packgen/src/main/resources/mobs/charoite_wisp.
{geo.json,animation.json,png}. Own art, no Mojang files. Then run packgen importOwnMobs and release.

Every cube is one item display in the game, so keep their number low. "light" is the light the cube gives off (0-15):
the body stays dark, only eyes, joints, crystals and wings shine.

Usage: python3 -I scripts/gen_charoite_wisp.py   (from the repository root)
"""
import json
import math
import random
from pathlib import Path

from PIL import Image

OUT = Path("packgen/src/main/resources/mobs")
W = H = 64


def c(v, a=255):
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255, a)


SC = [c(0x062227), c(0x0B3B44), c(0x1C8A93), c(0x6FE6EA), c(0xC8FBFF)]  # sculk turquoise, dark to bright
CH = [c(0x2B1545), c(0x5E3592), c(0x9B6BD6), c(0xE2C8FF)]  # charoite violet
SH = [c(0x24163F), c(0x3A2463), c(0x523488), c(0x6E49AE)]  # dark shell

# name, bone, origin, size, material, light, pivot, rotation; front is -z, x is mirrored in the game
CUBES = [
    ("thorax", "body", [-3, 13, -3], [6, 6, 6], "shell", 8, None, None),
    ("heart", "body", [-2, 12, -2], [4, 1, 4], "glow", 15, None, None),
    ("spike0", "body", [-1, 18, -1], [2, 5, 2], "crystal", 12, [0, 18, 0], [28, 0, 0]),
    ("spike1", "body", [1.2, 17.5, -0.5], [1, 4, 1], "crystal", 12, [1.7, 17.5, 0], [24, 0, 26]),
    ("spike2", "body", [-2.2, 17.5, -0.5], [1, 4, 1], "crystal", 12, [-1.7, 17.5, 0], [24, 0, -26]),
    ("skull", "head", [-2.5, 13.5, -7.5], [5, 4, 4], "shell", 8, None, None),
    ("eye_l", "head", [1.3, 14, -8], [2, 3, 3], "eye", 15, None, None),
    ("eye_r", "head", [-3.3, 14, -8], [2, 3, 3], "eye", 15, None, None),
    ("feeler_l", "head", [0.8, 17, -7], [0.6, 4, 0.6], "feeler", 10, [1.1, 17, -6.7], [-38, 0, 24]),
    ("feeler_r", "head", [-1.4, 17, -7], [0.6, 4, 0.6], "feeler", 10, [-1.1, 17, -6.7], [-38, 0, -24]),
    ("wing_fl", "wing_fl", [2, 18, -3], [12, 0.3, 5], "wing", 13, None, None),
    ("wing_fr", "wing_fr", [-14, 18, -3], [12, 0.3, 5], "wing_r", 13, None, None),
    ("wing_bl", "wing_bl", [2, 17, 1], [8, 0.3, 4], "wing", 13, None, None),
    ("wing_br", "wing_br", [-10, 17, 1], [8, 0.3, 4], "wing_r", 13, None, None),
    ("joint0", "tail0", [-1.5, 13.5, 2.5], [3, 3, 1.5], "glow", 15, None, None),
    ("tail0", "tail0", [-2.5, 12.5, 4], [5, 5, 4], "band", 9, None, None),
    ("joint1", "tail1", [-1.5, 13.5, 7.5], [3, 3, 1.5], "glow", 15, None, None),
    ("tail1", "tail1", [-2, 13, 9], [4, 4, 3], "band", 9, None, None),
    ("tail2", "tail2", [-1.5, 13.5, 12], [3, 3, 2], "band", 9, None, None),
    ("sting", "tail2", [-0.5, 14.5, 14], [1, 1, 5], "sting", 14, None, None),
] + [(f"shard{k}", "shards", [-0.5, 8.5, 8.5], [1, 3, 1], "crystal", 14, [0, 10, 0], [0, 45 + k * 90, 0]) for k in range(4)]

# name, parent, pivot, rest rotation
BONES = [("root", None, [0, 0, 0], None), ("body", "root", [0, 15, 0], [-12, 0, 0]), ("head", "body", [0, 15.5, -3], [22, 0, 0]),
         ("wing_fl", "body", [2, 18, -0.5], [0, -12, 22]), ("wing_fr", "body", [-2, 18, -0.5], [0, 12, -22]),
         ("wing_bl", "body", [2, 17, 3], [0, -34, 10]), ("wing_br", "body", [-2, 17, 3], [0, 34, -10]),
         ("tail0", "body", [0, 15, 3], [-14, 0, 0]), ("tail1", "tail0", [0, 15, 8], [-30, 0, 0]),
         ("tail2", "tail1", [0, 15, 12], [-38, 0, 0]), ("shards", "root", [0, 10, 0], None)]

FACES = ("north", "south", "east", "west", "up", "down")


def pixels(size, face):
    """Texture pixels of a face, at least one in each direction."""
    w, h, d = size
    fw, fh = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}[face]
    return max(1, round(fw)), max(1, round(fh))


def shaded(palette, t, r):
    """t from 0 (dark) to 1 (bright), with a little noise so faces do not look flat."""
    i = t * (len(palette) - 1) + r.uniform(-0.35, 0.35)
    return palette[max(0, min(len(palette) - 1, round(i)))]


def wing(x, y, fw, fh, outward):
    """A pointed wing with bright veins; outward is the direction of the tip in the texture."""
    t = (x if outward > 0 else fw - 1 - x) / max(fw - 1, 1)  # 0 at the body, 1 at the tip
    front = 0 if t < 0.8 else 1
    back = fh - 1 - (1 if t < 0.1 or t > 0.6 else 0) - (1 if t > 0.75 else 0) - (1 if t > 0.9 else 0)
    if y < front or y > max(back, front):
        return c(0, 0)
    if y == front:
        return CH[3]
    if y == back or (x * outward + y * 2) % 5 == 0:
        return SC[3]
    return c(0x9B6BD6, 170) if t > 0.55 else c(0x6FE6EA, 150)


def color(material, face, x, y, fw, fh, r):
    edge = min(x, y, fw - 1 - x, fh - 1 - y)
    down = y / max(fh - 1, 1)
    side = face in ("north", "south", "east", "west")
    if material == "shell":
        if side and edge > 0 and (x + 2 * y) % 5 == 0 and r.random() < 0.7:
            return CH[2]  # charoite veins
        return shaded(SH, 0.95 - 0.7 * down if side else 0.9 if face == "up" else 0.1, r)
    if material == "band":  # wasp bands along the tail (z runs over x on the sides and over y on top and bottom)
        z = x if face in ("east", "west") else y if face in ("up", "down") else -1
        if z >= 0 and z % 3 == 1:
            return CH[3]
        return shaded(SH, 0.8 - 0.6 * down if side else 0.8 if face == "up" else 0.1, r)
    if material == "glow":
        return SC[4] if edge > 0 else SC[3] if r.random() < 0.8 else SC[2]
    if material == "eye":
        if face == "north" or face in ("east", "west"):
            return SC[4] if y == 0 and x < fw - 1 else SC[3] if down < 0.6 else SC[2]
        return SC[3] if face == "up" else SC[1]
    if material == "crystal":
        return CH[3] if face == "up" else CH[0] if face == "down" else CH[3] if down < 0.3 else CH[2] if down < 0.75 else CH[1]
    if material == "feeler":
        return SC[4] if face == "up" or down < 0.3 else CH[2] if down < 0.7 else CH[1]
    if material == "sting":
        return CH[3] if face in ("up", "south") else CH[2]
    if face in ("up", "down"):
        return wing(x, y, fw, fh, 1 if material == "wing" else -1)
    return c(0, 0)


def layout():
    """Packs the faces of all cubes into the texture; equal cubes share their place. (name, face) -> (u, v, w, h)."""
    places, shared, jobs = {}, {}, []
    for name, _, _, size, material, *_ in CUBES:
        for face in FACES:
            key = (material, tuple(size), face)
            shared.setdefault(key, []).append((name, face))
            if len(shared[key]) == 1:
                jobs.append((key, pixels(size, face)))
    x = y = row = 0
    for key, (fw, fh) in sorted(jobs, key=lambda j: (-j[1][1], -j[1][0], str(j[0]))):
        if x + fw > W:
            x, y, row = 0, y + row, 0
        if y + fh > H:
            raise SystemExit("texture too small")
        for target in shared[key]:
            places[target] = (x, y, fw, fh)
        x, row = x + fw, max(row, fh)
    return places


def geo(places):
    bones = []
    for name, parent, pivot, rotation in BONES:
        bone = {"name": name, "pivot": pivot}
        if parent:
            bone["parent"] = parent
        if rotation:
            bone["rotation"] = rotation
        cubes = []
        for cube, owner, origin, size, _, light, cube_pivot, cube_rotation in CUBES:
            if owner != name:
                continue
            uv = {f: {"uv": list(places[cube, f][:2]), "uv_size": list(places[cube, f][2:])} for f in FACES}
            out = {"origin": origin, "size": size, "uv": uv, "light": light}
            if cube_pivot:
                out["pivot"] = cube_pivot
                out["rotation"] = cube_rotation
            cubes.append(out)
        if cubes:
            bone["cubes"] = cubes
        bones.append(bone)
    return {"format_version": "1.12.0", "minecraft:geometry": [{"description": {
        "identifier": "geometry.the_sift.charoite_wisp", "texture_width": W, "texture_height": H}, "bones": bones}]}


def kf(pairs):
    return {str(t): {"vector": v} for t, v in pairs}


def wave(length, period, axis, size, phase=0.0, step=0.1):
    """A sine as key frames; the plugin sends a pose every 0.1 seconds."""
    out = []
    for i in range(round(length / step) + 1):
        v = [0, 0, 0]
        v[axis] = round(size * math.sin(2 * math.pi * (i * step / period + phase)), 2) + 0.0
        out.append((round(i * step, 2), v))
    return kf(out)


def animations():
    beat = {"wing_fl": (30, 0.0), "wing_fr": (-30, 0.0), "wing_bl": (26, 0.25), "wing_br": (-26, 0.25)}
    idle = {bone: {"rotation": wave(2.0, 0.4, 2, size, phase)} for bone, (size, phase) in beat.items()}
    idle |= {
        "shards": {"rotation": kf([(0.0, [0, 0, 0]), (1.0, [0, 180, 0]), (2.0, [0, 360, 0])])},
        "body": {"position": wave(2.0, 2.0, 1, 0.8, step=0.25)},
        "tail0": {"rotation": wave(2.0, 2.0, 0, 5, 0.1, step=0.25)},
        "tail1": {"rotation": wave(2.0, 2.0, 0, 7, 0.0, step=0.25)},
        "tail2": {"rotation": wave(2.0, 2.0, 0, 9, -0.1, step=0.25)}}
    # the sting whips forward under the body while the shards spread
    attack = {
        "shards": {"scale": kf([(0.0, [1, 1, 1]), (0.2, [1.35, 1.35, 1.35]), (0.5, [1, 1, 1])])},
        "body": {"position": kf([(0.0, [0, 0, 0]), (0.2, [0, 0.5, -2]), (0.5, [0, 0, 0])]),
                 "rotation": kf([(0.0, [0, 0, 0]), (0.2, [-18, 0, 0]), (0.5, [0, 0, 0])])},
        "tail0": {"rotation": kf([(0.0, [0, 0, 0]), (0.2, [-22, 0, 0]), (0.5, [0, 0, 0])])},
        "tail1": {"rotation": kf([(0.0, [0, 0, 0]), (0.2, [-26, 0, 0]), (0.5, [0, 0, 0])])},
        "tail2": {"rotation": kf([(0.0, [0, 0, 0]), (0.2, [-24, 0, 0]), (0.5, [0, 0, 0])])}}
    return {"format_version": "1.8.0", "animations": {
        "idle": {"loop": True, "animation_length": 2.0, "bones": idle},
        "attack": {"animation_length": 0.5, "bones": attack},
        "blink": {"animation_length": 0.4, "bones": {
            "root": {"scale": kf([(0.0, [1, 1, 1]), (0.15, [0.1, 0.1, 0.1]), (0.25, [0.1, 0.1, 0.1]), (0.4, [1, 1, 1])])}}}}}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    places = layout()
    materials = {name: material for name, _, _, _, material, *_ in CUBES}
    img = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    r = random.Random(42)
    for (name, face), (u, v, fw, fh) in places.items():
        for y in range(fh):
            for x in range(fw):
                img.putpixel((u + x, v + y), color(materials[name], face, x, y, fw, fh, r))
    img.save(OUT / "charoite_wisp.png")
    (OUT / "charoite_wisp.geo.json").write_text(json.dumps(geo(places), indent=2) + "\n")
    (OUT / "charoite_wisp.animation.json").write_text(json.dumps(animations(), indent=2) + "\n")
    print("wrote", OUT / "charoite_wisp.{png,geo.json,animation.json}", len(CUBES), "cubes")


if __name__ == "__main__":
    main()

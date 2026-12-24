#!/usr/bin/env python3
"""Draws the Dark Sniffer: model, texture, animations (since alpha.42p, before that a 7 cube model with borrowed texture).

A heavy six-legged beast that the sculk has overgrown: humped shoulders under a ragged sculk mantle, bare ribs with
sculk light between them, bone spikes along the back, a bone mask with glowing eyes and a snout that opens to bite.
Our own model and art; it must not be a copy of the vanilla sniffer. Writes the GeckoLib-style files
packgen/src/main/resources/mobs/dark_sniffer.{geo.json,animation.json,png}; then run packgen importOwnMobs.

The plugin plays walk, attack, sniff and dig by name. Every cube is one item display in the game, so keep their number
low. "light" is the light a cube gives off (0-15).

Usage: python3 -I scripts/gen_dark_sniffer.py   (from the repository root)
"""
import json
import random
from pathlib import Path

from PIL import Image

OUT = Path("packgen/src/main/resources/mobs")
W = H = 192


def c(v, a=255):
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255, a)


NONE = (0, 0, 0, 0)
HIDE = [c(0x10141C), c(0x171E28), c(0x202A35), c(0x2B3843)]  # dark hide
SCULK = [c(0x041B21), c(0x072A32), c(0x0B3D46), c(0x11535C)]  # sculk growth
GLOW = [c(0x0E6F7A), c(0x1FA8B0), c(0x4FE3E6), c(0xC8FBFF)]
BONE = [c(0x77735F), c(0x9A957B), c(0xBDB799), c(0xDDD8BC)]

LEGS = [("front_left_leg", -8.5, -13, 8), ("front_right_leg", 8.5, -13, 8), ("mid_left_leg", -8, 0, 6), ("mid_right_leg", 8, 0, 6),
        ("back_left_leg", -7.5, 12, 7), ("back_right_leg", 7.5, 12, 7)]

# name, bone, origin, size, material, light, pivot, rotation; front is -z, x is mirrored in the game
CUBES = [
    ("torso", "body", [-10, 8, -8], [20, 13, 26], "hide", 0, None, None),
    ("shoulders", "body", [-12, 7, -19], [24, 17, 13], "hide", 0, None, None),
    ("mantle", "body", [-13, 14, -20], [26, 11, 17], "mantle", 2, None, None),
    ("back", "body", [-11, 14, -3], [22, 8, 20], "mantle", 2, None, None),
    ("heart", "body", [-10.4, 10, -4], [20.8, 7, 17], "veins", 13, None, None),
    ("spike0", "body", [-1.5, 23, -14], [3, 8, 3], "bone", 0, [0, 23, -12.5], [-28, 0, 0]),
    ("spike1", "body", [-1.5, 21, -4], [3, 7, 3], "bone", 0, [0, 21, -2.5], [-34, 0, 0]),
    ("spike2", "body", [-1, 20.5, 5], [2, 6, 2], "bone", 0, [0, 20.5, 6], [-40, 0, 0]),
    ("tail0", "tail", [-3, 12, 17], [6, 6, 8], "hide", 0, None, None),
    ("tail1", "tail", [-1.5, 13.5, 24], [3, 3, 9], "bone", 0, [0, 15, 24], [18, 0, 0]),
    ("skull", "head", [-8, 9, -30], [16, 13, 12], "hide", 0, None, None),
    ("mask", "head", [-8.5, 12, -32], [17, 11, 5], "mask", 0, None, None),
    ("eye_l", "head", [2.8, 17.5, -32.4], [4, 2, 1], "eye", 15, [4.8, 18.5, -32], [0, 0, -16]),
    ("eye_r", "head", [-6.8, 17.5, -32.4], [4, 2, 1], "eye", 15, [-4.8, 18.5, -32], [0, 0, 16]),
    ("sensor_l", "head", [4, 22, -27], [8, 9, 0.3], "sensor", 9, [4, 22, -27], [-20, -20, -12]),
    ("sensor_r", "head", [-12, 22, -27], [8, 9, 0.3], "sensor_r", 9, [-4, 22, -27], [-20, 20, 12]),
    ("ear_l", "ear_l", [8, 6, -27], [2, 14, 7], "ear", 0, None, None),
    ("ear_r", "ear_r", [-10, 6, -27], [2, 14, 7], "ear", 0, None, None),
    ("snout", "snout", [-6, 11, -40], [12, 5, 9], "snout", 0, None, None),
    ("teeth", "snout", [-5.5, 9, -39.5], [11, 2, 9], "teeth", 0, None, None),
    ("jaw", "jaw", [-5, 7, -38.5], [10, 2.5, 9], "jaw", 0, None, None),
] + [(leg, leg, [x - w / 2, 0, z - w / 2], [w, 10, w], "leg", 0, None, None) for leg, x, z, w in LEGS] + [
    (f"rib_{s}{k}", "body", [x, 8, z], [1.2, 11, 2], "bone", 0, [x, 19, z], [0, 0, 0])
    for s, x in (("l", 10.3), ("r", -11.5)) for k, z in ((0, -3), (1, 3), (2, 9))]

BONES = [("root", None, [0, 0, 0], None), ("body", "root", [0, 10, 0], None), ("tail", "body", [0, 15, 17], [-14, 0, 0]),
         ("head", "body", [0, 17, -18], [8, 0, 0]), ("snout", "head", [0, 14, -31], None), ("jaw", "head", [0, 9.5, -29.5], [6, 0, 0]),
         ("ear_l", "head", [8, 19, -24], [0, 0, 14]), ("ear_r", "head", [-8, 19, -24], [0, 0, -14])] + [
             (leg, "body", [x, 9, z], None) for leg, x, z, _ in LEGS]

FACES = ("north", "south", "east", "west", "up", "down")
SIDES = ("north", "south", "east", "west")


def pixels(size, face):
    """Texture pixels of a face, at least one in each direction."""
    w, h, d = size
    fw, fh = {"north": (w, h), "south": (w, h), "east": (d, h), "west": (d, h), "up": (w, d), "down": (w, d)}[face]
    return max(1, round(fw)), max(1, round(fh))


def shaded(palette, t, r, noise=0.45):
    """t from 0 (dark) to 1 (bright), with a little noise so faces do not look flat."""
    i = t * (len(palette) - 1) + r.uniform(-noise, noise)
    return palette[max(0, min(len(palette) - 1, round(i)))]


def bone(x, y, fw, fh, r):
    if r.random() < 0.06:
        return BONE[0]
    return shaded(BONE, 0.95 - 0.55 * y / max(fh - 1, 1), r, 0.35)


def color(material, face, x, y, fw, fh, r, fringe):
    down = y / max(fh - 1, 1)
    side = face in SIDES
    if material == "hide":
        return shaded(HIDE, (0.85 - 0.75 * down) if side else 0.8 if face == "up" else 0.0, r)
    if material == "mantle":  # sculk growth hanging over the flanks, ragged at the bottom, open below
        if face == "down":
            return NONE
        if side and y >= fringe[x]:
            return NONE
        if side and y == fringe[x] - 1:
            return SCULK[0]
        if r.random() < (0.05 if side else 0.08):
            return GLOW[2] if r.random() < 0.3 else GLOW[1]
        return shaded(SCULK, 0.95 - 0.7 * down if side else 0.75, r)
    if material == "veins":  # light between the ribs
        if face not in ("east", "west"):
            return NONE
        if y in (0, fh - 1) and r.random() < 0.6 or x in (0, fw - 1):
            return NONE
        return GLOW[2] if abs(down - 0.5) < 0.2 and r.random() < 0.6 else GLOW[1] if r.random() < 0.6 else GLOW[0]
    if material == "bone":
        return bone(x, y, fw, fh, r) if side else BONE[3] if face == "up" else BONE[0]
    if material == "mask":
        if face == "north":
            mid = abs(x - (fw - 1) / 2)
            if 2 <= mid <= 6 and 2 <= y <= 6:
                return HIDE[0]  # eye sockets
            if mid < 0.6 and y < 5 and y != 2 or (x, y) in ((3, 0), (4, 1), (12, 0), (12, 1), (2, 8), (3, 9), (14, 8)):
                return BONE[0]  # cracks
            if y == fh - 1 and x % 3 == 0:
                return NONE
        if face == "down":
            return BONE[0]
        return bone(x, y, fw, fh, r)
    if material == "eye":
        return GLOW[3] if y == 0 else GLOW[2]
    if material in ("sensor", "sensor_r"):  # sculk sensor tendrils: a forked branch, two pixels thick
        if face not in ("north", "south"):
            return NONE
        # the texture runs mirrored on the front, so the root is always at the head
        root_left = (material == "sensor") == (face == "south")
        u = x if root_left else fw - 1 - x
        up = fh - 1 - y
        if abs(up - u) <= 1 or 3 <= up <= 4 and u <= 1 or 2 <= u <= 6 and up == 1 or u == 1 and up > 4 or u == 6 and up == 2:
            return GLOW[2] if up >= 6 or u >= 6 else GLOW[0] if up >= 4 or u >= 4 else SCULK[3]
        return NONE
    if material == "ear":
        return shaded(SCULK, 0.9 - 0.7 * down, r) if down < 0.85 or r.random() < 0.6 else GLOW[1]
    if material == "snout":
        if face == "north":
            if y in (1, 2) and x in (2, 3, fw - 4, fw - 3):
                return HIDE[0]  # nostrils
            return bone(x, y, fw, fh, r)
        if face == "down":
            return c(0x3A1F33)
        if face == "up":
            return BONE[1] if x in (0, fw - 1) or y % 3 == 0 else shaded(BONE, 0.8, r, 0.3)
        return bone(x, y, fw, fh, r)
    if material == "teeth":
        if side:
            return BONE[3] if x % 2 == 0 and (y == 0 or x % 4 == 0) else NONE
        return NONE
    if material == "jaw":
        if face == "up":
            return c(0x3A1F33) if 0 < x < fw - 1 else BONE[2]
        return bone(x, y, fw, fh, r) if side else BONE[0]
    if material == "leg":
        if side:
            if y >= fh - 2:
                return BONE[3] if x % 3 != 2 else HIDE[0]  # claws
            if r.random() < 0.05:
                return GLOW[0]
            return shaded(HIDE, 0.75 - 0.7 * down, r)
        return HIDE[1] if face == "up" else BONE[0]
    raise SystemExit("unknown material " + material)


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
        out = {"name": name, "pivot": pivot}
        if parent:
            out["parent"] = parent
        if rotation:
            out["rotation"] = rotation
        cubes = []
        for cube, owner, origin, size, _, light, cube_pivot, cube_rotation in CUBES:
            if owner != name:
                continue
            uv = {f: {"uv": list(places[cube, f][:2]), "uv_size": list(places[cube, f][2:])} for f in FACES}
            entry = {"origin": origin, "size": size, "uv": uv, "light": light}
            if cube_pivot:
                entry["pivot"] = cube_pivot
                entry["rotation"] = cube_rotation
            cubes.append(entry)
        if cubes:
            out["cubes"] = cubes
        bones.append(out)
    return {"format_version": "1.12.0", "minecraft:geometry": [{"description": {
        "identifier": "geometry.the_sift.dark_sniffer", "texture_width": W, "texture_height": H}, "bones": bones}]}


def kf(*pairs):
    return {str(float(t)): {"vector": v} for t, v in pairs}


def turn(*pairs):
    """Key frames of a rotation about x."""
    return {"rotation": kf(*((t, [a, 0, 0]) for t, a in pairs))}


def animations():
    # tripod gait: front and back of one side step with the middle of the other
    a = turn((0, 24), (0.5, -24), (1, 24))
    b = turn((0, -24), (0.5, 24), (1, -24))
    walk = {leg: a if leg in ("front_left_leg", "mid_right_leg", "back_left_leg") else b for leg, *_ in LEGS}
    walk |= {"body": {"position": kf((0, [0, 0, 0]), (0.25, [0, 0.7, 0]), (0.5, [0, 0, 0]), (0.75, [0, 0.7, 0]), (1, [0, 0, 0])),
                      "rotation": kf((0, [0, 0, 1.5]), (0.5, [0, 0, -1.5]), (1, [0, 0, 1.5]))},
             "head": turn((0, 0), (0.25, 4), (0.5, 0), (0.75, 4), (1, 0)),
             "tail": {"rotation": kf((0, [0, 12, 0]), (0.5, [0, -12, 0]), (1, [0, 12, 0]))},
             "ear_l": {"rotation": kf((0, [0, 0, 0]), (0.25, [0, 0, 8]), (0.5, [0, 0, 0]), (0.75, [0, 0, 8]), (1, [0, 0, 0]))},
             "ear_r": {"rotation": kf((0, [0, 0, 0]), (0.25, [0, 0, -8]), (0.5, [0, 0, 0]), (0.75, [0, 0, -8]), (1, [0, 0, 0]))}}
    attack = {"head": turn((0, 0), (0.2, -20), (0.35, 22), (0.6, 0)),
              "snout": turn((0, 0), (0.2, -16), (0.35, 0), (0.6, 0)),
              "jaw": turn((0, 0), (0.2, 34), (0.35, 0), (0.6, 0)),
              "body": {"position": kf((0, [0, 0, 0]), (0.2, [0, 0, 1.5]), (0.35, [0, 0, -4]), (0.6, [0, 0, 0]))},
              "tail": turn((0, 0), (0.35, 20), (0.6, 0))}
    sniff = {"head": turn((0, 0), (0.5, -20)), "jaw": turn((0, 0), (0.5, 28)),
             "ear_l": {"rotation": kf((0, [0, 0, 0]), (0.5, [0, 0, 35]))},
             "ear_r": {"rotation": kf((0, [0, 0, 0]), (0.5, [0, 0, -35]))},
             "snout": turn((0, 0), (0.5, -8))}
    dig = {"head": turn((0, 22), (0.5, 32), (1, 22)), "snout": turn((0, 0), (0.25, -8), (0.5, 0), (0.75, -8), (1, 0)),
           "front_left_leg": turn((0, 0), (0.25, -32), (0.5, 0)), "front_right_leg": turn((0.5, 0), (0.75, -32), (1, 0)),
           "tail": {"rotation": kf((0, [0, 10, 0]), (0.5, [0, -10, 0]), (1, [0, 10, 0]))}}
    return {"format_version": "1.8.0", "animations": {
        "walk": {"loop": True, "animation_length": 1.0, "bones": walk},
        "attack": {"animation_length": 0.6, "bones": attack},
        "sniff": {"loop": "hold_on_last_frame", "animation_length": 0.5, "bones": sniff},
        "dig": {"loop": True, "animation_length": 1.0, "bones": dig}}}


def main():
    OUT.mkdir(parents=True, exist_ok=True)
    places = layout()
    materials = {name: material for name, _, _, _, material, *_ in CUBES}
    img = Image.new("RGBA", (W, H), NONE)
    r = random.Random(7)
    for (name, face), (u, v, fw, fh) in places.items():
        fringe = [fh - r.choice((0, 1, 1, 2, 3, 4)) for _ in range(fw)]
        for y in range(fh):
            for x in range(fw):
                img.putpixel((u + x, v + y), color(materials[name], face, x, y, fw, fh, r, fringe))
    img.save(OUT / "dark_sniffer.png")
    (OUT / "dark_sniffer.geo.json").write_text(json.dumps(geo(places), indent=2) + "\n")
    (OUT / "dark_sniffer.animation.json").write_text(json.dumps(animations(), indent=2) + "\n")
    print("wrote", OUT / "dark_sniffer.{png,geo.json,animation.json}", len(CUBES), "cubes")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Draws the Dark Sniffer: model, texture, animations (since alpha.42p, before that a 7 cube model with borrowed texture).

The silhouette of a sniffer gone bad: a big shaggy block of a body on six short legs, a low head with hanging ears and
a broad beak. The sculk has eaten it: bare ribs and spikes on the back, torn flanks with sculk light behind the ribs,
glowing eyes, fangs over the lower beak. Our own model and art; it must not be a copy of the vanilla sniffer. Writes
the GeckoLib-style files packgen/src/main/resources/mobs/dark_sniffer.{geo.json,animation.json,png}; then run packgen
importOwnMobs.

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
MOUTH = c(0x0E4A52)
BONE = [c(0x77735F), c(0x9A957B), c(0xBDB799), c(0xDDD8BC)]

LEGS = [(f"{row}_{side}_leg", x, z) for row, z in (("front", -12), ("mid", 0), ("back", 12)) for side, x in (("left", -8), ("right", 8))]

# name, bone, origin, size, material, light, pivot, rotation; front is -z, x is mirrored in the game
CUBES = [
    ("belly", "body", [-12, 5, -17], [24, 12, 35], "belly", 0, None, None),
    ("mantle", "body", [-13.5, 12, -18.5], [27, 17, 38], "mantle", 1, None, None),
    ("wound", "body", [-13.8, 15, -4], [27.6, 9, 17], "wound", 11, None, None),
    ("rib0", "body", [-6, 28, -14], [12, 2, 3], "bone", 0, None, None),
    ("rib1", "body", [-9, 28, -8], [18, 2, 3], "bone", 0, None, None),
    ("rib2", "body", [-8, 28, -2], [16, 2, 3], "bone", 0, None, None),
    ("rib3", "body", [-5, 28, 4], [10, 2, 3], "bone", 0, None, None),
    ("spike0", "body", [-1.5, 28, -14], [3, 7, 3], "bone", 0, [0, 28, -12.5], [-30, 0, 0]),
    ("spike1", "body", [-1.5, 28, -8], [3, 8, 3], "bone", 0, [0, 28, -6.5], [-34, 0, 0]),
    ("spike2", "body", [-1.5, 28, -2], [3, 6, 3], "bone", 0, [0, 28, -0.5], [-38, 0, 0]),
    ("skull", "head", [-7, 6, -29], [14, 15, 13], "skull", 0, None, None),
    ("eye_l", "head", [2.2, 16.2, -29.5], [5.2, 2.2, 4], "eye", 15, [4.8, 17.3, -28], [0, 0, -14]),
    ("eye_r", "head", [-7.4, 16.2, -29.5], [5.2, 2.2, 4], "eye", 15, [-4.8, 17.3, -28], [0, 0, 14]),
    ("ear_l", "ear_l", [7, 3, -28], [2, 16, 9], "ear", 0, None, None),
    ("ear_r", "ear_r", [-9, 3, -28], [2, 16, 9], "ear", 0, None, None),
    ("beak", "snout", [-7.5, 8, -40], [15, 7, 12], "beak", 0, None, None),
    ("fangs", "snout", [-7.8, 5, -40.3], [15.6, 3, 12.6], "fangs", 0, None, None),
    ("jaw", "jaw", [-7.5, 3.5, -40], [15, 4.4, 12], "jaw", 0, None, None),
] + [(leg, leg, [x - 3.5, 0, z - 3.5], [7, 9, 7], "leg", 0, None, None) for leg, x, z in LEGS]

BONES = [("root", None, [0, 0, 0], None), ("body", "root", [0, 10, 0], None), ("head", "body", [0, 15, -17], None),
         ("snout", "head", [0, 9, -28.5], None), ("jaw", "head", [0, 7, -28.5], None),
         ("ear_l", "head", [7, 19, -24], [0, 0, 10]), ("ear_r", "head", [-7, 19, -24], [0, 0, -10])] + [
             (leg, "body", [x, 9, z], None) for leg, x, z in LEGS]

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
    if material == "skull":
        if face == "north" and y < 6:
            return HIDE[0]  # dark sockets behind the eyes
        if side and down < 0.35 or face == "up":
            return GLOW[1] if r.random() < 0.05 else shaded(SCULK, 0.8, r)
        return shaded(HIDE, 0.8 - 0.6 * down, r)
    if material in ("mantle", "belly"):  # shaggy: every strand ends at its own height
        if face == "down":
            return NONE if material == "mantle" else HIDE[0]
        if side and y >= fringe[x]:
            return NONE
        if material == "belly":
            return HIDE[0] if side and y == fringe[x] - 1 else shaded(HIDE, 0.95 - 0.6 * down, r)
        if side and y == fringe[x] - 1:
            return SCULK[0]
        if r.random() < (0.025 if side else 0.05):
            return GLOW[2] if r.random() < 0.3 else GLOW[1]
        return shaded(SCULK, 0.95 - 0.65 * down + (0.15 if side and x % 3 == 0 else 0) if side else 0.8, r)
    if material == "wound":  # torn flank: ribs with sculk light between them
        if face not in ("east", "west"):
            return NONE
        mid = abs(x - (fw - 1) / 2) / (fw / 2)
        if abs(y - (fh - 1) / 2) > (fh / 2) * (1 - mid ** 3) - fringe[x] % 2:
            return NONE
        if x % 4 == 1:
            return BONE[1] if y < 3 else BONE[0]
        return GLOW[1] if abs(down - 0.5) < 0.25 and r.random() < 0.7 else GLOW[0] if r.random() < 0.7 else SCULK[1]
    if material == "bone":
        return bone(x, y, fw, fh, r) if side else BONE[3] if face == "up" else BONE[0]
    if material == "eye":
        return GLOW[3] if y == 0 else GLOW[2]
    if material == "ear":  # hanging, frayed at the end
        if y >= fh - 1 - (x * 7 + 3) % 4 and side:
            return NONE
        return GLOW[1] if r.random() < 0.03 else shaded(SCULK, 0.95 - 0.7 * down, r)
    if material == "beak":
        nostril = x in (3, 4, fw - 5, fw - 4)
        if face == "north" and nostril and y < 2 or face == "up" and nostril and y >= fh - 2:
            return HIDE[0]
        if face == "down":
            return MOUTH
        # cracks running down from the top edge
        if face == "north" and (x, y) in ((7, 0), (7, 1), (8, 2), (8, 3), (12, 5), (1, 4)) or face == "up" and x == 7 and y > 4 and y != 7:
            return HIDE[2]
        if side and y == fh - 1:
            return BONE[0]
        return bone(x, y, fw, fh, r)
    if material == "fangs":  # hang over the lower beak: long at the corners, short between
        if not side or face == "south":
            return NONE
        long = x in (1, fw - 2) or x % 5 == 1
        return BONE[3] if long and y < 3 or x % 5 == 3 and y < 1 else NONE
    if material == "jaw":
        if face == "up":
            return MOUTH if 0 < x < fw - 1 else BONE[2]
        return (BONE[1] if r.random() < 0.7 else BONE[0]) if side else BONE[0]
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
             "ear_l": {"rotation": kf((0, [0, 0, 0]), (0.25, [0, 0, 8]), (0.5, [0, 0, 0]), (0.75, [0, 0, 8]), (1, [0, 0, 0]))},
             "ear_r": {"rotation": kf((0, [0, 0, 0]), (0.25, [0, 0, -8]), (0.5, [0, 0, 0]), (0.75, [0, 0, -8]), (1, [0, 0, 0]))}}
    attack = {"head": turn((0, 0), (0.2, -20), (0.35, 22), (0.6, 0)),
              "snout": turn((0, 0), (0.2, -14), (0.35, 0), (0.6, 0)),
              "jaw": turn((0, 0), (0.2, 28), (0.35, 0), (0.6, 0)),
              "body": {"position": kf((0, [0, 0, 0]), (0.2, [0, 0, 1.5]), (0.35, [0, 0, -4]), (0.6, [0, 0, 0]))}}
    sniff = {"head": turn((0, 0), (0.5, -20)), "jaw": turn((0, 0), (0.5, 20)),
             "ear_l": {"rotation": kf((0, [0, 0, 0]), (0.5, [0, 0, 35]))},
             "ear_r": {"rotation": kf((0, [0, 0, 0]), (0.5, [0, 0, -35]))},
             "snout": turn((0, 0), (0.5, -8))}
    dig = {"head": turn((0, 22), (0.5, 32), (1, 22)), "snout": turn((0, 0), (0.25, -8), (0.5, 0), (0.75, -8), (1, 0)),
           "front_left_leg": turn((0, 0), (0.25, -32), (0.5, 0)), "front_right_leg": turn((0.5, 0), (0.75, -32), (1, 0)),}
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

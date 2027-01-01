#!/usr/bin/env python3
"""Moves worlds with villages to the new version of the mod, and to newer versions of the game: python3 test/worlds.py

Compares what the village was like before with what it is like afterwards. Needs the jars of the new version in build/release, and builds
those of the last release itself, from the commit in releases.json.
"""
import json
import os
import re
import shutil
import subprocess
import time
import uuid

from servers import BUILD, FLAT, NEWEST, ROOT, VERSION, Problem, Server, Tag, options, read_nbt, run_all, server, tag, write_nbt

ALL = {"overworld": "minecraft:overworld", "nether": "minecraft:the_nether", "far": "test:far"}
GROUND = {"overworld": -60, "nether": 100, "far": -60}
RADIUS = 48
CONFIG = {"villageRadius": RADIUS, "daysBetweenNewcomers": 0}
LONGEST_WAIT = 420
PLAYER = uuid.UUID("12345678-1234-4234-8234-123456789abc")
TRAVELLER = [1234567, -7654321, 2345678, -8765432]
TRAVELLER_EMERALDS = 13
FAR_AWAY = 1 << 60
# Long enough for the village to stop looking for a way in from outside, which there is none of in the Nether.
LONG_AGO = -100000
AXE = "minecraft:iron_axe"


def number(minecraft):
    return tuple(map(int, minecraft.split(".")))


def at_least(minecraft, other):
    return number(minecraft) >= number(other)


# The last release

def last_release():
    releases = json.loads((ROOT / "releases.json").read_text())
    return [(version, about["commit"]) for version, about in releases.items() if about["status"] == "published" and version != VERSION][-1:] \
        or [(version, about["commit"]) for version, about in releases.items()][-1:]


def old_jars(servers):
    """Builds them if they are not there yet. Returns their folder and version."""
    version, commit = last_release()[0]
    clone = BUILD / "old" / version
    folder = clone / "build/release"
    if not all(s.released(folder, version).exists() for s in servers):
        if not clone.exists():
            subprocess.run(["git", "clone", "-q", str(ROOT), str(clone)], check=True)
            subprocess.run(["git", "checkout", "-q", commit], cwd=clone, check=True)
        subprocess.run(["./gradlew", "release", "--max-workers=2"], cwd=clone, check=True, env=os.environ)
        subprocess.run(["./gradlew", "--stop"], cwd=clone, check=True, env=os.environ)
    return folder, version


# What is saved

def file_of(world, minecraft, dimension):
    """Where the villages of this dimension are saved."""
    if at_least(minecraft, "26.1"):
        space, path = ALL[dimension].split(":")
        return world / "dimensions" / space / path / "data/bellstead/villages.dat"
    folder = {"overworld": world, "nether": world / "DIM-1", "far": world / "dimensions/test/far"}[dimension]
    return folder / "data/bellstead_villages.dat"


def contents(root, minecraft):
    return root["data"] if at_least(minecraft, "26.1") else root["data"]["villages"]


def item(stack):
    """What it is, how many there are, how worn it is and what is on it. However it is written."""
    parts = stack.get("components", stack.get("tag", {}))
    magic = parts.get("minecraft:enchantments", parts.get("Enchantments", {}))
    if isinstance(magic, list):
        magic = {one["id"]: one["lvl"] for one in magic}
    magic = magic.get("levels", magic)
    return stack["id"], stack.get("count", stack.get("Count", 1)), parts.get("minecraft:damage", parts.get("Damage", 0)), tuple(sorted(magic.items()))


def summary(path, minecraft):
    """All there is to know about the villages in this file, apart from what goes by itself as time passes."""
    data = contents(read_nbt(path), minecraft).plain()
    result = {}
    for village in data["villages"]:
        people = {r["id"]: "-".join(map(str, r["entity"])) for r in village["residents"]}
        result[village["name"]] = {
            "center": village["center"],
            "residents": {people[r["id"]]: (r["name"]["given"], r["name"]["family"], r["status"], r["adult"], r.get("life"), people.get(r.get("partner")),
                                            sorted(people[p] for p in r.get("parents", []))) for r in village["residents"]},
            "households": sorted((h["name"], sorted(people[m] for m in h["members"]), sorted(item(stack) for stack in h.get("carried", [])),
                                  sorted((w["item"], w["count"], w["last_day"]) for w in h.get("wares", []))) for h in village["households"]),
            "houses": sorted(h["beds"] for h in village["houses"]),
            "reputation": {who: about["points"] for who, about in village.get("reputation", {}).items()},
            "buildings": [(b["design"], b["rotation"], b["corner"], b["size"], b["front"], sorted(people.get(p) for p in b.get("meant_for", []))) for b in village.get("buildings", [])],
            "ground": village.get("player_ground"),
        }
    journeys = [(j["from"], [(t["resident"]["name"]["given"], sorted(item(s) for s in t["entity"].get("Inventory", [])),
                              [(item(o["buy"]), item(o["sell"])) for o in t["entity"].get("Offers", {}).get("Recipes", [])]) for t in j["people"]],
                 sorted(item(s) for s in j["household"].get("carried", []))) for j in data.get("journeys", [])]
    return {"villages": result, "journeys": journeys}


def stack(minecraft, name, count, worn=0, magic=None):
    """Something the way this version saves it."""
    magic = magic or {}
    if not at_least(minecraft, "1.20.5"):
        parts = {"tag": {"Damage": worn, "Enchantments": [{"id": one, "lvl": Tag(2, lvl)} for one, lvl in magic.items()]}} if worn else {}
        return tag({"id": name, "Count": Tag(1, count), **parts})
    levels = dict(magic) if at_least(minecraft, "1.21.5") else {"levels": dict(magic)}
    parts = {"components": {"minecraft:damage": worn, "minecraft:enchantments": levels}} if worn else {}
    return tag({"id": name, "count": count, **parts})


def add_history(path, minecraft):
    """What would take days to come about: a player they know, something special they own, and a traveller who is on the way."""
    root = read_nbt(path)
    data = contents(root, minecraft)
    village = data["villages"].value[0]
    village.value["reputation"] = tag({str(PLAYER): {"points": 42, "day": Tag(4, 1), "earned": 3}})
    village.value["player_ground"] = Tag(12, [3 | 2 << 32, 5, 6, 7, 8])
    family = village["households"].value[0]
    carried = family.value.setdefault("carried", Tag(9, []))
    carried.value.append(stack(minecraft, AXE, 1, 7, {"minecraft:efficiency": 2}))
    # Nothing that anyone eats or needs for their work.
    carried.value.append(stack(minecraft, "minecraft:diamond", 33))
    family.value["wares"] = tag([{"item": "minecraft:stone_axe", "count": 1, "last_day": Tag(4, FAR_AWAY)}])
    life = tag({"id": 0, "entity": Tag(11, TRAVELLER), "name": {"given": "Quill", "family": "Tinker"}, "status": "alive", "adult": True,
                "household": 1, "anchor": Tag(11, [0, 64, 0]), "brought_savings": True, "life": {"age": 30, "vigour": 2}})
    entity = tag({"Inventory": [stack(minecraft, "minecraft:emerald", TRAVELLER_EMERALDS)], "Age": 0, "Xp": 150,
                  "VillagerData": {"type": "minecraft:taiga", "profession": "minecraft:toolsmith", "level": 3}, "UUID": Tag(11, TRAVELLER),
                  "Offers": {"Recipes": [{"buy": stack(minecraft, "minecraft:coal", 15), "sell": stack(minecraft, "minecraft:emerald", 1), "maxUses": 16, "xp": 2}]}})
    household = tag({"id": 1, "name": "Tinker", "members": [], "carried": [stack(minecraft, "minecraft:emerald", 9)], "last_day": Tag(4, FAR_AWAY)})
    data.value["journeys"] = tag([{"from": "Elsewhere", "to": village["id"], "arrives_at": Tag(4, FAR_AWAY), "household": household,
                                   "people": [{"resident": life, "entity": entity}]}])
    write_nbt(path, root)


def let_travellers_arrive(path, minecraft):
    root = read_nbt(path)
    for journey in contents(root, minecraft)["journeys"]:
        journey.value["arrives_at"] = Tag(4, LONG_AGO)
    write_nbt(path, root)


# The world

def far_away(world):
    """A flat dimension that is not one of the game's."""
    pack = world / "datapacks/far"
    (pack / "data/test/dimension").mkdir(parents=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {"description": "", "pack_format": 15, "supported_formats": [15, 999], "min_format": 15, "max_format": 999}}))
    settings = {**json.loads(FLAT["generator-settings"]), "structure_overrides": []}
    (pack / "data/test/dimension/far.json").write_text(json.dumps({"type": "minecraft:overworld", "generator": {"type": "minecraft:flat", "settings": settings}}))


def there(dimension, command):
    return f"execute in {ALL[dimension]} positioned 0 {GROUND[dimension]} 0 run {command}"


def stop_time(s):
    """Or people would eat, earn and get older between two looks."""
    answers = [s.run("gamerule doDaylightCycle false"), s.run("gamerule advance_time false")]
    s.run("time set 1000")
    return answers


def settle(s, dimension):
    """Two houses with three beds, for five grown-ups and a child, so that one of them will want to build a house."""
    y = GROUND[dimension]
    edge = RADIUS + 16
    s.run(there(dimension, f"forceload add {-edge} {-edge} {edge} {edge}"))
    time.sleep(20)
    if dimension == "nether":
        # A cave of their own, where no lava gets in. Beds much deeper below the roof would not count as part of a village.
        s.run(there(dimension, f"fill -20 {y - 1} -20 20 {y + 12} 20 stone hollow"))
    for x in (-12, 6):
        commands = [f"fill {x} {y - 1} -12 {x + 6} {y + 3} -7 oak_planks hollow", f"setblock {x + 3} {y} -7 oak_door[facing=north,half=lower]",
                    f"setblock {x + 3} {y + 1} -7 oak_door[facing=north,half=upper]"]
        for bed in (x + 1, x + 3, x + 5):
            commands += [f"setblock {bed} {y} -10 red_bed[facing=north,part=foot]", f"setblock {bed} {y} -11 red_bed[facing=north,part=head]"]
        for command in commands:
            s.run(there(dimension, command))
    s.run(there(dimension, f"setblock 0 {y} 0 bell"))
    for i in range(6):
        s.run(there(dimension, f"summon villager {i - 2} {y} 3 {{PersistenceRequired:1b{',Age:-24000' if i == 5 else ''}}}"))


def wait_for(seconds, condition, what):
    deadline = time.time() + seconds
    while not condition():
        if time.time() > deadline:
            raise Problem(what())
        time.sleep(3)


def on_disk(s, dimension):
    """The village as the server has saved it just now."""
    s.run("save-all flush")
    time.sleep(1)
    path = file_of(s.folder / "world", s.minecraft, dimension)
    villages = contents(read_nbt(path), s.minecraft).plain()["villages"] if path.exists() else []
    return villages[0] if villages else None


def about(s, dimension):
    """What the game says: the villages, how many people there are, and all their emeralds."""
    everything = s.run(there(dimension, "villages"))
    if "bellstead.village.title" in everything:
        # Forge for 1.21.1 does not know any words of mods on a server, so look at what it means.
        village = on_disk(s, dimension)
        name, people = village["name"], sum(r["status"] == "alive" for r in village["residents"])
        emeralds = sum(item(stack)[1] for h in village["households"] for stack in h.get("carried", []) if stack["id"] == "minecraft:emerald")
        bags = s.run(there(dimension, "execute as @e[type=villager,distance=..100] run data get entity @s Inventory"))
        emeralds += sum(int(re.search(r"count: (\d+)", one)[1]) for one in re.findall(r'\{[^{}]*"minecraft:emerald"[^{}]*\}', bags))
        listed = f"{name}, population {people}, at {' '.join(map(str, village['center']))}"
    else:
        found = re.match(r"(.+?), population (\d+)", everything)
        money = re.search(r"All together they have (\d+) emeralds", everything)
        if not found or not money:
            raise Problem(f"{s}: no village in the {dimension}: {everything[:200]!r}")
        name, people, emeralds, listed = found[1], int(found[2]), int(money[1]), s.run(there(dimension, "villages list")).strip()
    return {"list": listed, "name": name, "people": people, "emeralds": emeralds, "guard": guard(s, dimension)}


def guard(s, dimension):
    """How strong the guard of this village is, if it has one."""
    who = "@e[type=villager,limit=1,distance=..100,nbt={VillagerData:{profession:\"bellstead:guard\"}}]"
    answers = []
    for attribute in ("max_health", "armor"):
        for name in (f"minecraft:{attribute}", f"minecraft:generic.{attribute}"):
            found = re.search(r" is (-?[\d.]+)", s.run(there(dimension, f"attribute {who} {name} get")))
            if found:
                answers.append(float(found[1]))
    return answers


def is_ready(s, dimension):
    """Everyone has settled, and somebody has begun to build where there is ground for it."""
    everything = s.run(there(dimension, "villages"))
    if "bellstead.village.title" in everything:
        village = on_disk(s, dimension)
        return len(village["residents"]) == 6 and everything.count("village.family") == 2 and (dimension == "nether" or "village.building" in everything)
    return ", population 6" in everything and everything.count(" family: ") == 2 and (dimension == "nether" or "New house" in everything)


def save(s, world, dimensions):
    """Stops the server and keeps what it saved. Returns what is in it."""
    said = {dimension: about(s, dimension) for dimension in dimensions}
    s.stop()
    s.check_log()
    shutil.rmtree(world, ignore_errors=True)
    shutil.copytree(s.folder / "world", world)
    return said


def begin(s, jar, world, dimensions):
    with s.lock:
        s.prepare(jar, FLAT, config=CONFIG)
        far_away(s.folder / "world")
        try:
            s.start()
            s.wait_until_ready()
            stop_time(s)
            for dimension in dimensions:
                settle(s, dimension)
            wait_for(LONGEST_WAIT, lambda: all(is_ready(s, dimension) for dimension in dimensions),
                     lambda: f"{s}: nobody settled: " + "; ".join(s.run(there(dimension, "villages"))[:300] for dimension in dimensions))
            said = save(s, world, dimensions)
        finally:
            s.kill()
    for dimension in dimensions:
        add_history(file_of(world, s.minecraft, dimension), s.minecraft)
    return said, {dimension: summary(file_of(world, s.minecraft, dimension), s.minecraft) for dimension in dimensions}


def differences(before, after, where=""):
    """What is not the same, in words."""
    if isinstance(before, dict) and isinstance(after, dict):
        for key in {**before, **after}:
            if key not in before or key not in after:
                yield f"{where} {key}: {'new' if key in after else 'gone'}"
            else:
                yield from differences(before[key], after[key], f"{where} {key}")
    elif isinstance(before, list) and isinstance(after, list):
        lost, added = [one for one in before if one not in after], [one for one in after if one not in before]
        if lost or added:
            yield f"{where}: {lost} became {added}"
    elif before != after:
        yield f"{where}: {before} became {after}"


def move(s, jar, world, dimensions, said_before, saved_before, extra_emeralds):
    """Opens the world with this server, and compares."""
    with s.lock:
        s.prepare(jar, FLAT, world=world, config=CONFIG)
        try:
            s.start()
            s.wait_until_ready()
            # Long enough for the village to be looked after a few times.
            time.sleep(25)
            said = save(s, world, dimensions)
        finally:
            s.kill()
    saved = {dimension: summary(file_of(world, s.minecraft, dimension), s.minecraft) for dimension in dimensions}
    problems = list(differences(saved_before, saved))
    for dimension in dimensions:
        expected = {**said_before[dimension], "emeralds": said_before[dimension]["emeralds"] + extra_emeralds}
        problems += differences(expected, said[dimension], f"/villages in {dimension}")
    if problems:
        raise Problem(f"{s} changed: " + "; ".join(problem[:900] for problem in problems[:6]))
    return said


def arrive(s, jar, world, dimensions, said):
    """In the end the traveller gets there, with everything they had."""
    for dimension in dimensions:
        let_travellers_arrive(file_of(world, s.minecraft, dimension), s.minecraft)
    with s.lock:
        s.prepare(jar, FLAT, world=world, config=CONFIG)
        try:
            s.start()
            s.wait_until_ready()
            wait_for(LONGEST_WAIT, lambda: all(about(s, d)["people"] == 7 for d in dimensions), lambda: f"{s}: the traveller does not arrive")
            time.sleep(5)
            for dimension in dimensions:
                now = about(s, dimension)
                wanted = said[dimension]["emeralds"] + TRAVELLER_EMERALDS + 9
                if now["emeralds"] != wanted:
                    raise Problem(f"{s}: the traveller should have brought {TRAVELLER_EMERALDS + 9} emeralds, but there are {now['emeralds']} instead of {wanted}")
                trades = s.run(f"data get entity {uuid.UUID(bytes=b''.join(part.to_bytes(4, 'big', signed=True) for part in TRAVELLER))} Offers")
                if "coal" not in trades or "15" not in trades:
                    raise Problem(f"{s}: the traveller forgot their trade: {trades[:200]}")
            s.stop()
            s.check_log()
        finally:
            s.kill()


class Move:
    """A world that goes from server to server. The first jar is always that of the last release, like the worlds that players have."""

    def __init__(self, *stops, dimensions=("overworld",), keeps_new=False):
        self.stops, self.dimensions, self.keeps_new = stops, dimensions, keeps_new

    def __repr__(self):
        return " to ".join(map(str, self.stops)) + (" with two files" if self.keeps_new else " with the new jar" if len(self.stops) == 2 and self.stops[0] is self.stops[1] else "")

    def play(self, old):
        folder, version = old
        world = BUILD / "results/worlds" / repr(self).replace(" ", "_")
        shutil.rmtree(world, ignore_errors=True)
        first, *others = self.stops
        said, saved = begin(first, first.released(folder, version), world, self.dimensions)
        if self.keeps_new:
            return self.keep_new(world, folder, version, others)
        for stop in others:
            said = move(stop, stop.released(), world, self.dimensions, said, saved, 0)
        arrive(others[-1], others[-1].released(), world, self.dimensions, said)
        shutil.rmtree(world)

    def keep_new(self, world, folder, version, others):
        """The last release forgot the old village and founded a new one. That is the one that goes on."""
        second, last = others
        with second.lock:
            second.prepare(second.released(folder, version), FLAT, world=world, config=CONFIG)
            try:
                second.start()
                second.wait_until_ready()
                wait_for(LONGEST_WAIT, lambda: "population 6" in second.run(there("overworld", "villages")), lambda: f"{second}: no new village")
                time.sleep(15)
                said = save(second, world, self.dimensions)
            finally:
                second.kill()
        saved = {d: summary(file_of(world, second.minecraft, d), second.minecraft) for d in self.dimensions}
        move(last, last.released(), world, self.dimensions, said, saved, 0)
        shutil.rmtree(world)


def main():
    args = options(__doc__, only=dict(default=".*", help="only moves whose name matches this regular expression"))
    moves = [Move(s, s) for s in Server.all]
    for loader in ("fabric", "forge", "neoforge"):
        versions = [server(minecraft, loader) for minecraft in dict.fromkeys(("1.20.1", "1.21.1", "26.1.2", NEWEST))]
        moves.append(Move(*versions, dimensions=tuple(ALL)))
        moves.append(Move(versions[0], versions[-1], dimensions=tuple(ALL)))
        moves.append(Move(versions[1], versions[2], versions[-1], keeps_new=True))
    moves = [m for m in moves if re.search(args.only, repr(m)) and (args.mc is None or any(s.minecraft == args.mc for s in m.stops))
             and (args.loader is None or m.stops[0].loader == args.loader)]
    old = old_jars({s for m in moves for s in m.stops})
    run_all(moves, lambda m: m.play(old), 3)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Lets real villages live on for a while in a normal world: python3 test/days.py --days 10 (after ./gradlew release)

Writes down what /villages says about each of them every day, in build/results/days.
"""
import re
import shutil
import time
from pathlib import Path

from servers import BUILD, NEWEST, Problem, options, read_nbt, server

KINDS = ("plains", "desert", "savanna", "snowy", "taiga")
RADIUS = 96
LONGEST_DAY = 3600
PLACES = [(0, 0), (4000, 0), (0, 4000), (-4000, 0), (0, -4000)]


def find(s, amount):
    """The bells of some villages, one of every kind first."""
    found = []
    for i in range(amount):
        x, z = PLACES[i % len(PLACES)]
        answer = s.run(f"execute positioned {x} 64 {z} run locate structure minecraft:village_{KINDS[i % len(KINDS)]}")
        match = re.search(r"\[(-?\d+), ~, (-?\d+)\]", answer)
        if not match:
            print(f"no {KINDS[i % len(KINDS)]} village: {answer}")
            continue
        found.append((KINDS[i % len(KINDS)], int(match[1]), int(match[2])))
    if not found:
        raise Problem("There are no villages")
    return found


def saved(s):
    """The villages as they are in the file, by name."""
    s.run("save-all flush")
    path = s.folder / "world/dimensions/minecraft/overworld/data/bellstead/villages.dat"
    for _ in range(60):
        if path.exists():
            break
        time.sleep(1)
    data = read_nbt(path)["data"].plain()
    return {village["name"]: village for village in data["villages"]}, data.get("journeys", [])


def emeralds(text):
    match = re.search(r"All together they have (\d+) emeralds, and food for (-?\d+) days", text)
    return (int(match[1]), int(match[2])) if match else (0, 0)


def check_people(before, now, journeys, log):
    """Nobody disappears without a reason: whoever is gone has died of something the log knows about, or has gone to live elsewhere."""
    travelling = {tuple(person["resident"]["entity"]) for journey in journeys for person in journey["people"]}
    living = {tuple(r["entity"]) for village in now.values() for r in village["residents"] if r["status"] in ("alive", "infected")}
    for name, village in before.items():
        if name not in now:
            if any(r["status"] == "alive" for r in village["residents"]):
                raise Problem(f"{name} is gone, with everyone in it")
            continue
        later = {r["id"]: r for r in now[name]["residents"]}
        for resident in village["residents"]:
            if resident["status"] != "alive":
                continue
            who = f"{resident['name']['given']} {resident['name']['family']} of {name}"
            after = later.get(resident["id"])
            if after is None:
                raise Problem(f"{who} has been forgotten")
            given = resident["name"]["given"]
            if after["status"] == "dead" and not re.search(rf"{re.escape(given)} .*(died|was |fell|drowned|burned|hit|blew|suffocated|withered|froze|starved|went|walked|tried|experienced|left)", log):
                raise Problem(f"{who} died of nothing in particular")
            if after["status"] == "gone" and tuple(after["entity"]) not in travelling | living:
                raise Problem(f"{who} has disappeared")


def main():
    args = options(__doc__, days=dict(type=int, default=10), villages=dict(type=int, default=5), seed=dict(default="20270101"),
                   jar=dict(type=Path, help="another jar than the one in build/release, for example to compare how long a tick takes"))
    s = server(args.mc or NEWEST, args.loader or "neoforge")
    results = BUILD / "results/days"
    results.mkdir(parents=True, exist_ok=True)
    began = time.time()
    with open(results / f"{s}-{args.villages}-villages{f'-{args.jar.stem}' if args.jar else ''}.txt", "w") as diary:
        def write(line):
            print(line, flush=True)
            diary.write(line + "\n")
            diary.flush()

        s.prepare(args.jar or s.released(), {"level-seed": args.seed, "view-distance": 6, "simulation-distance": 6, "sync-chunk-writes": "false", "difficulty": "normal"})
        try:
            s.start(memory=6000)
            s.wait_until_ready()
            for rule in ("gamerule spectatorsGenerateChunks false", "gamerule advance_weather false"):
                s.run(rule)
            places = find(s, args.villages)
            edge = RADIUS + 16
            for kind, x, z in places:
                # The game does not hold this many chunks at once.
                for dx in (-edge, 0):
                    s.run(f"forceload add {x + dx} {z - edge} {x + dx + edge} {z + edge}")
            time.sleep(90)
            s.run("time set 0")
            before, journeys = saved(s)
            founded = {name: sum(r["status"] == "alive" for r in village["residents"]) for name, village in before.items()}
            write(f"{len(before)} villages: {founded}")
            if len(before) < len(places):
                write(f"only {len(before)} of {len(places)} places have a village with a bell")
            sales = {name: 0 for name in before}
            for day in range(1, args.days + 1):
                since = time.time()
                # Once in the afternoon and once in the morning, because the market is forgotten overnight.
                for ticks, is_afternoon in ((10800, True), (13200, False)):
                    done = s.text().count("Sprint completed")
                    s.run(f"tick sprint {ticks}")
                    while s.text().count("Sprint completed") == done:
                        if s.process.poll() is not None or time.time() - since > LONGEST_DAY:
                            raise Problem(f"the server is stuck, see {s.log}")
                        time.sleep(1)
                    now, journeys = saved(s)
                    for name, village in sorted(now.items()):
                        x, y, z = village["center"]
                        text = s.run(f"execute positioned {x} {y} {z} run villages")
                        market = re.search(r"Market today: (\d+) sales", text)
                        if is_afternoon and market:
                            sales[name] = sales.get(name, 0) + int(market[1])
                        if not is_afternoon:
                            money, food = emeralds(text)
                            people = [r for r in village["residents"] if r["status"] == "alive"]
                            write(f"day {day:3} {name:14} people {len(people):3} children {sum(not r['adult'] for r in people):2} houses {len(village['houses']):3}"
                                  f" emeralds {money:5} food {food:4} days, sales so far {sales.get(name, 0):5}, dead {sum(r['status'] == 'dead' for r in village['residents'])}"
                                  f" gone {sum(r['status'] == 'gone' for r in village['residents'])} guards {len(village.get('guards', []))}")
                            diary.write("    " + text + "\n")
                    check_people(before, now, journeys, s.text())
                    before = {**before, **now}
                write(f"day {day} took {int(time.time() - since)} seconds")
            tick = s.run("tick query")
            write(tick)
            problems = []
            for name, people in founded.items():
                alive = sum(r["status"] == "alive" for r in now.get(name, {"residents": []})["residents"])
                if people >= 4 and alive < people / 2:
                    problems.append(f"{name} went from {people} people to {alive}")
                if people >= 6 and sales.get(name, 0) == 0:
                    problems.append(f"nobody in {name} sold anything")
            s.stop()
            s.check_log()
            shutil.copy(s.log, results / f"{s}.log")
            if problems:
                raise Problem("; ".join(problems))
        except Problem as problem:
            write(f"FAILED {s}: {problem}")
            raise SystemExit(1) from None
        finally:
            s.kill()
        write(f"ALL DONE: {args.days} days passed, after {int(time.time() - began) // 60} minutes")


if __name__ == "__main__":
    main()

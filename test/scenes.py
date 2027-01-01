#!/usr/bin/env python3
"""Plays all scenes from src/gametest on every server: python3 test/scenes.py (after ./gradlew scenes)."""
import shutil
import time

from servers import BUILD, FLAT, Problem, chosen, options, run_all

LEAST = 64
LONGEST = 45 * 60


def main():
    args = options(__doc__, scenes=dict(default=".*", help="only scenes whose name matches this regular expression"),
                   repeats=dict(type=int, default=1, help="play each of them this many times"))

    def play(server):
        with server.lock:
            server.prepare(server.scenes(), FLAT)
            results = server.folder / "scenes.txt"
            try:
                server.start(options=[f"-Dbellstead.scenes={args.scenes}", f"-Dbellstead.repeats={args.repeats}"])
                deadline = time.time() + LONGEST * args.repeats
                while server.process.poll() is None:
                    if time.time() > deadline:
                        raise Problem(f"takes too long, see {server.log}")
                    time.sleep(2)
            finally:
                server.kill()
            kept = BUILD / "results/scenes"
            kept.mkdir(parents=True, exist_ok=True)
            shutil.copy(server.log, kept / f"{server}.log")
            if not results.exists():
                raise Problem(f"stopped halfway, see {kept / f'{server}.log'}")
            lines = results.read_text().splitlines()
            (kept / f"{server}.txt").write_text("\n".join(lines) + "\n")
            problems = [line for line in lines if line.startswith("FAILED")]
            if problems or not lines[-1].startswith("ALL SCENES DONE:") or not lines[-1].endswith(", 0 failed"):
                raise Problem("; ".join(problems) or lines[-1])
            played = int(lines[-1].split()[3])
            if args.scenes == ".*" and played < LEAST:
                raise Problem(f"only {played} scenes were played")
            return lines[-1]

    run_all(chosen(args), play, 3)


if __name__ == "__main__":
    main()

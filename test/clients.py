#!/usr/bin/env python3
"""Joins every server with the real game and takes a picture of all that the mod draws: python3 test/clients.py (after ./gradlew release scenes).

The pictures end up in build/results/clients. Have a look at them: this only notices when there is no picture at all.
"""
import os
import re
import shutil
import subprocess
import threading
import time

from PIL import Image

from servers import BUILD, FLAT, Problem, chosen, java, options, run_all

MAIN = BUILD / "client"
INSTALLING = threading.Lock()
TIME_TO_JOIN = 420
TIME_TO_DRAW = 45
LEAST_COLORS = 500


def launch(server, folder, extra, environment, log):
    version = f"fabric:{server.minecraft}:{server.version}" if server.loader == "fabric" else f"{server.loader}::{server.version}"
    command = ["python3", "-m", "portablemc", "--main-dir", str(MAIN), "start", version, "--mc-dir", str(folder), "--bin-dir", str(folder / "bin"),
               "--jvm", java(server.java), "-u", "Tester", "--resolution", "1280x720", "--join-server", "127.0.0.1", "--join-server-port", str(server.port),
               "--jvm-arg=-Xmx2G", *extra]
    return subprocess.Popen(command, cwd=folder, env=environment, stdout=log, stderr=subprocess.STDOUT, start_new_session=True)


def prepare(server, folder):
    shutil.rmtree(folder, ignore_errors=True)
    (folder / "mods").mkdir(parents=True)
    (folder / "config").mkdir()
    for jar in [server.released(), *server.library_mods()]:
        if not jar.exists():
            raise Problem(f"{jar} has not been built")
        shutil.copy(jar, folder / "mods")
    (folder / "options.txt").write_text("onboardAccessibility:false\nskipMultiplayerWarning:true\njoinedFirstServer:true\ntutorialStep:none\n"
                                        "pauseOnLostFocus:false\nrenderDistance:4\nmaxFps:20\nguiScale:2\nsoundCategory_master:0.0\nnarrator:0\n")
    if server.loader == "neoforge" and server.minecraft.startswith("26."):
        (folder / "config/fml.toml").write_text("earlyWindowControl = false\n")


def main():
    args = options(__doc__)

    def look(server):
        results = BUILD / "results/clients"
        results.mkdir(parents=True, exist_ok=True)
        folder = MAIN / "games" / server.name
        prepare(server, folder)
        screen = f":{server.port - 25500}"
        environment = {**os.environ, "DISPLAY": screen, "LIBGL_ALWAYS_SOFTWARE": "1"}
        extra = []
        if tuple(map(int, server.minecraft.split(".")[:2])) >= (26, 4):
            environment["VK_ICD_FILENAMES"] = "/usr/share/vulkan/icd.d/lvp_icd.json"
            extra.append("--jvm-arg=-Drenderpearl.vulkan.allowcpudevice=true")
        log = results / f"{server}.log"
        display = game = None
        with server.lock, open(log, "w") as output:
            try:
                with INSTALLING:
                    for attempt in range(5):
                        if launch(server, folder, [*extra, "--dry"], environment, output).wait() == 0:
                            break
                        time.sleep(60)
                    else:
                        raise Problem(f"the game could not be installed, see {log}")
                server.prepare(server.scenes(), FLAT)
                server.start(options=["-Dbellstead.picture=true"])
                server.wait_until_ready()
                display = subprocess.Popen(["Xvfb", screen, "-screen", "0", "1280x720x24", "-nolisten", "tcp"], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                time.sleep(2)
                game = launch(server, folder, extra, environment, output)
                deadline = time.time() + TIME_TO_JOIN
                while "Tester joined the game" not in server.text():
                    if game.poll() is not None or time.time() > deadline:
                        picture(environment, results / f"{server}-failed.png")
                        raise Problem(f"did not join, see {log}")
                    time.sleep(1)
                time.sleep(TIME_TO_DRAW)
                taken = results / f"{server}.png"
                picture(environment, taken)
                if game.poll() is not None or "Tester left the game" in server.text():
                    raise Problem(f"left again, see {log}")
                colors = len(Image.open(taken).convert("RGB").getcolors(1280 * 720))
                if colors < LEAST_COLORS:
                    raise Problem(f"there is hardly anything to see in {taken}")
                for name, text in (("server", server.text()), ("game", log.read_text(errors="replace"))):
                    for line in text.splitlines():
                        if "bellstead" in line.lower() and re.search(r"/(ERROR|FATAL)\]|Exception|missing model|Unable to load|^\s*at ", line):
                            raise Problem(f"the {name} has trouble: {line.strip()[:300]}")
                return str(taken)
            finally:
                for process in (game, display):
                    if process is not None and process.poll() is None:
                        if process is game:
                            os.killpg(process.pid, 9)
                        else:
                            process.terminate()
                        process.wait()
                server.kill()

    run_all(chosen(args), look, 2)


def picture(environment, to):
    subprocess.run(["import", "-window", "root", str(to)], env=environment, timeout=60, check=True)


if __name__ == "__main__":
    main()

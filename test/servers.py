"""Ordinary servers for every jar of the mod, for the other scripts here. Everything they need is downloaded into build/servers."""
import argparse
import gzip
import json
import os
import re
import shutil
import signal
import socket
import struct
import subprocess
import threading
import time
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
BUILD = ROOT / "build"
TARGETS = json.loads((ROOT / "gradle/targets.json").read_text())
VERSION = re.search(r"^mod_version=(.+)$", (ROOT / "gradle.properties").read_text(), re.M)[1]
NEWEST = list(TARGETS)[-1]
# NeoForge was still the same as Forge for this version, and runs the same jar.
NEOFORGE_1_20_1 = "1.20.1-47.1.106"
FABRIC_INSTALLER = "2.0.1"
MAVEN = {"fabric": "https://maven.fabricmc.net/net/fabricmc", "forge": "https://maven.minecraftforge.net/net/minecraftforge",
         "neoforge": "https://maven.neoforged.net/releases/net/neoforged"}
PASSWORD = "bellstead"
FLAT = {
    "level-type": r"minecraft\:flat", "generate-structures": "false", "spawn-monsters": "false", "view-distance": "4", "simulation-distance": "4",
    "sync-chunk-writes": "false", "difficulty": "normal",
    "generator-settings": '{"biome":"minecraft:the_void","layers":[{"block":"minecraft:bedrock","height":1},'
                          '{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}]}',
}


class Problem(Exception):
    """Something is not as it should be."""


def java(version):
    return f"/usr/lib/jvm/java-{version}-openjdk-amd64/bin/java"


def download(url, to):
    """Tries a few times, because some hosts are moody."""
    to.parent.mkdir(parents=True, exist_ok=True)
    if to.exists():
        return to
    for attempt in range(5):
        try:
            with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "mod-tests"}), timeout=120) as response:
                part = to.with_name(to.name + ".part")
                part.write_bytes(response.read())
                part.rename(to)
                return to
        except OSError as error:
            if attempt == 4:
                raise Problem(f"Could not download {url}: {error}") from None
            time.sleep(20 * (attempt + 1))


class Server:
    """One version of the game on one loader."""
    all = []

    def __init__(self, minecraft, loader, build):
        self.minecraft, self.loader, self.build = minecraft, loader, build
        self.name = f"{minecraft}-{loader}"
        self.folder = BUILD / "servers" / self.name
        self.java = TARGETS[minecraft]["java"]
        self.port = 25600 + len(Server.all)
        properties = dict(line.split("=", 1) for line in (ROOT / f"versions/{minecraft}-{build}/gradle.properties").read_text().split())
        self.fabric_api = properties.get("fabric_api")
        self.version = (properties["fabric_loader"] if loader == "fabric" else f"{minecraft}-{properties['forge']}" if loader == "forge"
                        else NEOFORGE_1_20_1 if loader != build else properties["neoforge"])
        self.lock = threading.Lock()
        self.process = None
        Server.all.append(self)

    def __repr__(self):
        return self.name

    def released(self, folder=BUILD / "release", version=VERSION):
        return folder / f"bellstead-{self.build}-{self.minecraft}-{version}.jar"

    def scenes(self, folder=BUILD / "scenes"):
        return folder / f"bellstead-{self.build}-{self.minecraft}-scenes.jar"

    def library_mods(self):
        """What the mod needs besides itself."""
        if self.loader != "fabric":
            return []
        name = f"fabric-api-{self.fabric_api}.jar"
        return [download(f"{MAVEN['fabric']}/fabric-api/fabric-api/{self.fabric_api}/{name}".replace("+", "%2B"), BUILD / "downloads" / name)]

    def install(self):
        done = self.folder / "installed.txt"
        if done.exists() and done.read_text() == self.version:
            return
        shutil.rmtree(self.folder, ignore_errors=True)
        self.folder.mkdir(parents=True)
        if self.loader == "fabric":
            name = f"fabric-installer-{FABRIC_INSTALLER}.jar"
            installer = download(f"{MAVEN['fabric']}/fabric-installer/{FABRIC_INSTALLER}/{name}", BUILD / "downloads" / name)
            what = ["server", "-mcversion", self.minecraft, "-loader", self.version, "-downloadMinecraft", "-dir", str(self.folder)]
        else:
            kind = "forge" if self.loader == "forge" or self.version == NEOFORGE_1_20_1 else "neoforge"
            name = f"{kind}-{self.version}-installer.jar"
            installer = download(f"{MAVEN[self.loader]}/{kind}/{self.version}/{name}", BUILD / "downloads" / self.loader / name)
            what = ["--installServer"]
        for attempt in range(5):
            with open(self.folder / "install.log", "w") as log:
                # Whatever runs the installer does not matter much, but old ones do not work with every Java.
                if subprocess.run([java(self.java), "-jar", str(installer), *what], cwd=self.folder, stdout=log, stderr=log).returncode == 0:
                    done.write_text(self.version)
                    return
            time.sleep(60)
        raise Problem(f"{self} could not be installed, see {self.folder / 'install.log'}")

    def command(self, memory, options):
        start = [java(self.java), f"-Xmx{memory}M", *options]
        if self.loader == "fabric":
            return start + ["-jar", "fabric-server-launch.jar", "nogui"]
        # Some only check the version of Java first.
        script = (self.folder / "run.sh").read_text()
        arguments = re.findall(r"^(?:exec )?\S*java\S* (.*)$", script, re.M)[-1].replace('"$@"', "").split()
        return start + [part for part in arguments if "user_jvm_args" not in part] + ["nogui"]

    def prepare(self, mod, properties, world=None, config=None):
        """Empties the server, and gives it this mod and world."""
        self.install()
        for name in ("world", "mods", "config", "logs", "crash-reports"):
            shutil.rmtree(self.folder / name, ignore_errors=True)
        (self.folder / "scenes.txt").unlink(missing_ok=True)
        (self.folder / "mods").mkdir()
        if mod:
            for jar in [mod, *self.library_mods()]:
                if not jar.exists():
                    raise Problem(f"{jar} has not been built")
                shutil.copy(jar, self.folder / "mods")
        if config:
            (self.folder / "config").mkdir()
            (self.folder / "config/bellstead.toml").write_text("".join(f"{name} = {value}\n" for name, value in config.items()))
        if world:
            shutil.copytree(world, self.folder / "world")
            (self.folder / "world/session.lock").unlink(missing_ok=True)
        (self.folder / "eula.txt").write_text("eula=true\n")
        everywhere = {"online-mode": "false", "white-list": "false", "max-tick-time": "-1", "pause-when-empty-seconds": "-1", "server-port": self.port,
                      "enable-rcon": "true", "rcon.port": self.port + 100, "rcon.password": PASSWORD, "broadcast-rcon-to-ops": "false"}
        (self.folder / "server.properties").write_text("".join(f"{name}={value}\n" for name, value in {**everywhere, **properties}.items()))

    def start(self, memory=1800, options=()):
        self.log = self.folder / "console.log"
        self.output = open(self.log, "w")
        self.process = subprocess.Popen(self.command(memory, options), cwd=self.folder, stdin=subprocess.PIPE, stdout=self.output, stderr=subprocess.STDOUT)

    def text(self):
        return self.log.read_text(errors="replace")

    def wait_until_ready(self, seconds=600):
        """Until it listens to commands, which is after the world is there."""
        deadline = time.time() + seconds
        while "RCON running on" not in self.text():
            if self.process.poll() is not None or time.time() > deadline:
                raise Problem(f"{self} does not start, see {self.log}")
            time.sleep(1)
        self.rcon = Rcon(self.port + 100)

    def run(self, command):
        return self.rcon.run(command)

    def stop(self, seconds=240):
        """Lets it save the world."""
        if self.process is None:
            return
        try:
            if self.process.poll() is None:
                self.process.stdin.write(b"stop\n")
                self.process.stdin.flush()
                self.process.wait(seconds)
        except (subprocess.TimeoutExpired, OSError):
            raise Problem(f"{self} does not stop, see {self.log}") from None
        finally:
            self.kill()

    def kill(self):
        if self.process is not None:
            if self.process.poll() is None:
                self.process.send_signal(signal.SIGKILL)
                self.process.wait()
            self.output.close()
            self.process = None

    def check_log(self):
        """Nothing the mod did went wrong."""
        lines = self.text().splitlines()
        for i, line in enumerate(lines):
            # Loaders add to everything in a trace which mods have changed it, so only look at what is really from this mod there.
            is_trouble = re.search(r"^\s*at .*(isensehostility|bellstead\$)", line) if line.lstrip().startswith("at ") \
                else "bellstead" in line.lower() and re.search(r"/(ERROR|FATAL)\]|Exception|Failed to (save|load|parse|read)", line)
            if is_trouble:
                raise Problem(f"{self} has trouble, see {self.log}:{i + 1}: {line.strip()[:300]}")


for _minecraft, _about in TARGETS.items():
    for _build, _runs_on in _about["loaders"].items():
        for _name in _runs_on:
            Server(_minecraft, _name.lower(), _build)


def server(minecraft, loader):
    return next(s for s in Server.all if s.minecraft == minecraft and s.loader == loader)


class Rcon:
    """Runs commands on a server and returns what it answers."""

    def __init__(self, port):
        self.socket = socket.create_connection(("127.0.0.1", port), timeout=3600)
        self.number = 0
        self.send(3, PASSWORD)

    def receive(self, length):
        data = b""
        while len(data) < length:
            part = self.socket.recv(length - len(data))
            if not part:
                raise Problem("The server hung up")
            data += part
        return data

    def send(self, kind, text):
        self.number += 1
        body = struct.pack("<ii", self.number, kind) + text.encode() + b"\0\0"
        self.socket.sendall(struct.pack("<i", len(body)) + body)

    def packet(self):
        body = self.receive(struct.unpack("<i", self.receive(4))[0])
        return struct.unpack("<i", body[:4])[0], body[8:-2].decode(errors="replace")

    def run(self, command):
        # Long answers come in pieces. The answer to something it does not know marks the end.
        while self.number == 1:
            if self.packet()[0] == -1:
                raise Problem("Wrong password")
            break
        self.send(2, command)
        wanted = self.number
        answer = []
        number, text = self.packet()
        while number != wanted:
            number, text = self.packet()
        answer.append(text)
        if len(text.encode()) >= 4000:
            self.send(100, "")
            end = self.number
            while True:
                number, text = self.packet()
                if number == end:
                    break
                answer.append(text)
        return "".join(answer)


# The format the game saves things in

class Tag:
    """What is saved with the kind of each value, so that it can be written again. Lists and compounds hold more of these."""

    def __init__(self, kind, value, inner=0):
        self.kind, self.value, self.inner = kind, value, inner

    def __getitem__(self, key):
        return self.value[key]

    def __contains__(self, key):
        return key in self.value

    def __iter__(self):
        return iter(self.value)

    def __len__(self):
        return len(self.value)

    def get(self, key, otherwise=None):
        return self.value[key].plain() if key in self.value else otherwise

    def plain(self):
        if self.kind == 10:
            return {key: tag.plain() for key, tag in self.value.items()}
        if self.kind == 9:
            return [tag.plain() for tag in self.value]
        return self.value


NUMBERS = {1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}
ARRAYS = {7: "b", 11: "i", 12: "q"}


def read_nbt(path):
    data = path.read_bytes()
    data = gzip.decompress(data) if data[:2] == b"\x1f\x8b" else data
    at = 0

    def number(form):
        nonlocal at
        size = struct.calcsize(form)
        at += size
        return struct.unpack(form, data[at - size:at])[0]

    def text():
        nonlocal at
        size = number(">H")
        at += size
        return data[at - size:at].decode("utf-8", "surrogatepass")

    def value(kind):
        nonlocal at
        if kind in NUMBERS:
            return Tag(kind, number(NUMBERS[kind]))
        if kind == 8:
            return Tag(kind, text())
        if kind == 9:
            inner, size = number(">b"), number(">i")
            return Tag(kind, [value(inner) for _ in range(size)], inner)
        if kind == 10:
            found = {}
            while (inner := number(">b")) != 0:
                name = text()
                found[name] = value(inner)
            return Tag(kind, found)
        size = number(">i")
        form = f">{size}{ARRAYS[kind]}"
        at += struct.calcsize(form)
        return Tag(kind, list(struct.unpack(form, data[at - struct.calcsize(form):at])))

    kind = number(">b")
    text()
    return value(kind)


def write_nbt(path, root):
    out = bytearray()

    def text(words):
        out.extend(struct.pack(">H", len(words.encode())) + words.encode())

    def value(tag):
        if tag.kind in NUMBERS:
            out.extend(struct.pack(NUMBERS[tag.kind], tag.value))
        elif tag.kind == 8:
            text(tag.value)
        elif tag.kind == 9:
            inner = tag.value[0].kind if tag.value else 0
            out.extend(struct.pack(">bi", inner, len(tag.value)))
            for one in tag.value:
                value(one)
        elif tag.kind == 10:
            for name, one in tag.value.items():
                out.append(one.kind)
                text(name)
                value(one)
            out.append(0)
        else:
            out.extend(struct.pack(f">i{len(tag.value)}{ARRAYS[tag.kind]}", len(tag.value), *tag.value))

    out.append(root.kind)
    text("")
    value(root)
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(gzip.compress(bytes(out)))


def tag(value):
    """Plain Python as something to save. Whole numbers become ints; use Tag for anything else."""
    if isinstance(value, Tag):
        return value
    if isinstance(value, bool):
        return Tag(1, int(value))
    if isinstance(value, int):
        return Tag(3, value)
    if isinstance(value, str):
        return Tag(8, value)
    if isinstance(value, list):
        return Tag(9, [tag(one) for one in value])
    return Tag(10, {name: tag(one) for name, one in value.items()})


# Running a lot of them

def options(description, **more):
    """What all scripts have in common: which servers to use."""
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("--mc", help="only this version of the game")
    parser.add_argument("--loader", help="only this loader")
    for name, about in more.items():
        parser.add_argument("--" + name.replace("_", "-"), **about)
    return parser.parse_args()


def chosen(args):
    found = [s for s in Server.all if args.mc in (None, s.minecraft) and args.loader in (None, s.loader)]
    if not found:
        raise SystemExit("There is no such server.")
    return found


def run_all(things, test, at_once):
    """Runs the test for everything, and ends with an error if any of them fails."""
    failed = []
    began = time.time()

    def attempt(thing):
        try:
            result = test(thing)
            print(f"passed {thing}" + (f": {result}" if result else ""), flush=True)
        except Exception as problem:
            failed.append(thing)
            print(f"FAILED {thing}: {problem if isinstance(problem, Problem) else repr(problem)}", flush=True)

    with ThreadPoolExecutor(at_once) as pool:
        list(pool.map(attempt, things))
    print(f"ALL DONE: {len(things) - len(failed)} passed, {len(failed)} failed, after {int(time.time() - began) // 60} minutes", flush=True)
    raise SystemExit(1 if failed else 0)

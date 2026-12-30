#!/usr/bin/env python3
"""Publishes the jars in build/release to CurseForge. Needs nothing but Python.

    publish.py plan      prints which builds were asked for, for the workflow
    publish.py check     shows what would be uploaded, without uploading anything
    publish.py upload    uploads it

The settings come from environment variables:
    MINECRAFT, LOADER        "all", or only one of them
    RELEASE_TYPE             release, beta or alpha
    CURSEFORGE_PROJECT_ID    the number under "About Project" on the project's page
    CURSEFORGE_TOKEN         made at https://authors.curseforge.com/account/api-tokens
"""
import json
import os
import re
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path

API = "https://minecraft.curseforge.com/api"
ROOT = Path(__file__).resolve().parents[2]
TARGETS = json.loads((ROOT / "gradle/targets.json").read_text())
PROPERTIES = dict(line.split("=", 1) for line in (ROOT / "gradle.properties").read_text().splitlines() if "=" in line)
VERSION = PROPERTIES["mod_version"]


class Problem(Exception):
    """Something the person who started this has to know about."""


def wanted():
    """All builds that were asked for, as (Minecraft version, loader the build is for)."""
    minecraft = os.environ.get("MINECRAFT") or "all"
    loader = os.environ.get("LOADER") or "all"
    builds = [
        (version, build)
        for version, about in TARGETS.items()
        for build, runs_on in about["loaders"].items()
        if minecraft in ("all", version) and (loader == "all" or loader in (name.lower() for name in runs_on))
    ]
    if not builds:
        raise Problem(f"There is no build for {loader} on Minecraft {minecraft}.")
    return builds


def plan():
    """One job for each Minecraft version, because that shares the most work."""
    jobs = {}
    for version, build in wanted():
        jobs.setdefault(version, []).append(f"{version}-{build}")
    print("matrix=" + json.dumps({"include": [{"minecraft": version, "only": ",".join(names)} for version, names in jobs.items()]}))


def request(path, token, body=None, content_type=None):
    headers = {"X-Api-Token": token, "User-Agent": "curseforge-publish", "Accept": "application/json"}
    if content_type:
        headers["Content-Type"] = content_type
    try:
        with urllib.request.urlopen(urllib.request.Request(API + path, data=body, headers=headers), timeout=300) as response:
            return json.load(response)
    except urllib.error.HTTPError as error:
        text = error.read().decode(errors="replace")
        try:
            text = json.loads(text)["errorMessage"]
        except (ValueError, KeyError, TypeError):
            text = text[:300]
        hint = " Is the CURSEFORGE_TOKEN secret right?" if error.code in (401, 403) else ""
        raise Problem(f"CurseForge answered {error.code}: {text}{hint}") from None
    except (urllib.error.URLError, TimeoutError) as error:
        raise Problem(f"CurseForge could not be reached: {error}") from None


class GameVersions:
    """CurseForge has its own numbers for versions, loaders and so on, and several for the same name. Only one kind of each is right."""

    def __init__(self, token):
        kinds = {kind["id"]: kind["slug"] for kind in request("/game/version-types", token)}
        self.ids = {(kinds.get(v["gameVersionTypeID"]), v["name"].lower()): v["id"] for v in request("/game/versions", token)}

    def find(self, kind, name):
        try:
            return self.ids[kind, name.lower()]
        except KeyError:
            raise Problem(f"CurseForge does not know {name} as a {kind} yet.") from None

    def of(self, minecraft, build):
        about = TARGETS[minecraft]
        series = "minecraft-" + "-".join(minecraft.split(".")[:2])
        return (
            [self.find(series, minecraft), self.find("java", f"Java {about['java']}")]
            + [self.find("modloader", name) for name in about["loaders"][build]]
            + [self.find("environment", side) for side in ("Client", "Server")]
        )


def changelog():
    text = (ROOT / "CHANGELOG.md").read_text()
    found = re.search(rf"^## {re.escape(VERSION)}\b.*?\n(.*?)(?=^## |\Z)", text, re.M | re.S)
    if not found or not found[1].strip():
        raise Problem(f"CHANGELOG.md says nothing about {VERSION}.")
    return found[1].strip()


def title(minecraft, build):
    about = TARGETS[minecraft]
    return f"{PROPERTIES['mod_name']} {VERSION} for {' and '.join(about['loaders'][build])} {minecraft}" + (" (LTS)" if about["lts"] else "")


def form(details, jar):
    """The two parts CurseForge wants, and what separates them."""
    border = uuid.uuid4().hex
    return b"\r\n".join([
        f"--{border}".encode(),
        b'Content-Disposition: form-data; name="metadata"',
        b"Content-Type: application/json",
        b"",
        json.dumps(details).encode(),
        f"--{border}".encode(),
        f'Content-Disposition: form-data; name="file"; filename="{jar.name}"'.encode(),
        b"Content-Type: application/java-archive",
        b"",
        jar.read_bytes(),
        f"--{border}--".encode(),
        b"",
    ]), f"multipart/form-data; boundary={border}"


def report(line):
    print(line, flush=True)
    summary = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary:
        with open(summary, "a") as file:
            file.write(line + "\n\n")


def publish(for_real):
    project = os.environ.get("CURSEFORGE_PROJECT_ID", "").strip()
    token = os.environ.get("CURSEFORGE_TOKEN", "").strip()
    release_type = os.environ.get("RELEASE_TYPE") or "release"
    if release_type not in ("release", "beta", "alpha"):
        raise Problem(f"The release type cannot be {release_type}.")
    if for_real and not project.isdigit():
        raise Problem("The repository variable CURSEFORGE_PROJECT_ID has to be the project's number.")
    if for_real and not token:
        raise Problem("The repository secret CURSEFORGE_TOKEN is missing.")

    # Everything is looked up before the first upload, so that a mistake does not leave a release half published.
    versions = GameVersions(token) if token or for_real else None
    news = changelog()
    files = []
    for minecraft, build in wanted():
        jar = ROOT / "build/release" / f"{PROPERTIES['mod_id']}-{build}-{minecraft}-{VERSION}.jar"
        if not jar.is_file():
            raise Problem(f"{jar.name} has not been built.")
        details = {
            "changelog": news,
            "changelogType": "markdown",
            "displayName": title(minecraft, build),
            "gameVersions": versions.of(minecraft, build) if versions else [],
            "releaseType": release_type,
        }
        if build == "fabric":
            details["relations"] = {"projects": [{"slug": "fabric-api", "type": "requiredDependency"}]}
        files.append((jar, details))

    if not for_real:
        for jar, details in files:
            report(f"Would upload {jar.name} as \"{details['displayName']}\", {release_type}, game versions {details['gameVersions'] or 'not looked up'}")
        if not versions:
            report("There is no token, so CurseForge was not asked about its game versions.")
        return

    failed = 0
    for jar, details in files:
        try:
            number = request(f"/projects/{project}/upload-file", token, *form(details, jar))["id"]
            report(f"Uploaded {jar.name} as \"{details['displayName']}\" (file {number})")
        except Problem as problem:
            failed += 1
            report(f"Not uploaded: {jar.name}. {problem}")
    if failed:
        raise Problem(f"{failed} of {len(files)} files were not uploaded. Run this again for only those, or the others are there twice.")


if __name__ == "__main__":
    try:
        {"plan": plan, "check": lambda: publish(False), "upload": lambda: publish(True)}[sys.argv[1]]()
    except (KeyError, IndexError):
        sys.exit(__doc__)
    except Problem as problem:
        report(f"Error: {problem}")
        if os.environ.get("GITHUB_ACTIONS"):
            print(f"::error::{problem}")
        sys.exit(1)

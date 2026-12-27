#!/usr/bin/env python3
"""Downloads JDK 25 (Adoptium) into libs-cp/, which git ignores, for build.sh and the other scripts.

    python3 tools/setup_build.py

Only needed where there is no JDK 25 yet. Gradle gets everything else by itself.
"""
import hashlib
import json
import os
import platform
import shutil
import tarfile
import urllib.request
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LIBS = ROOT / "libs-cp"
OS = {"Darwin": "mac", "Windows": "windows", "Linux": "linux"}[platform.system()]


def get(url):
    req = urllib.request.Request(url, headers={"User-Agent": "setup-build"})
    with urllib.request.urlopen(req, timeout=120) as r:
        return r.read()


def get_json(url):
    return json.loads(get(url))


def fetch(url, dest, digest, algo="sha1"):
    """Downloads url to dest unless it is already there; the hash must match."""
    if dest.exists() and hashlib.new(algo, dest.read_bytes()).hexdigest() == digest:
        return dest
    data = get(url)
    if hashlib.new(algo, data).hexdigest() != digest:
        raise SystemExit(f"wrong {algo} for {url}")
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_bytes(data)
    return dest


def setup_jdk():
    home = LIBS / "jdk-25"
    if home.exists():
        return
    arch = "aarch64" if platform.machine().lower() in ("arm64", "aarch64") else "x64"
    pkg = get_json("https://api.adoptium.net/v3/assets/latest/25/hotspot"
                   f"?architecture={arch}&image_type=jdk&os={OS}")[0]["binary"]["package"]
    print(f"JDK 25: {pkg['name']} ({pkg['size'] // 1048576} MB)", flush=True)
    archive = fetch(pkg["link"], LIBS / pkg["name"], pkg["checksum"], "sha256")
    tmp = LIBS / "jdk-tmp"
    shutil.rmtree(tmp, ignore_errors=True)
    opener = zipfile.ZipFile if archive.suffix == ".zip" else tarfile.open
    with opener(archive) as a:
        a.extractall(tmp)
    top = next(p for p in tmp.iterdir() if p.is_dir())
    os.rename(top / "Contents/Home" if OS == "mac" else top, home)
    shutil.rmtree(tmp)
    archive.unlink()


if __name__ == "__main__":
    LIBS.mkdir(exist_ok=True)
    setup_jdk()

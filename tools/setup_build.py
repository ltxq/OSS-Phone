#!/usr/bin/env python3
"""Gets everything build.sh needs on this machine, so classpath.txt never has to be copied between computers.

    python3 tools/setup_build.py          Minecraft 26.3 (classpath.txt)
    python3 tools/setup_build.py 26.2     Minecraft 26.2 (classpath-26.2.txt)

Downloads JDK 25 (Adoptium), the Minecraft client and libraries (Mojang), Fabric loader and Fabric API
(maven.fabricmc.net) into libs-cp/, which git ignores. Files already there with the right hash are kept.
"""
import hashlib
import io
import json
import os
import platform
import shutil
import sys
import tarfile
import urllib.request
import zipfile
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LIBS = ROOT / "libs-cp"
FABRIC = "https://maven.fabricmc.net/"
MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json"
LOADER = "0.20.1"
CENTRAL = "https://repo1.maven.org/maven2/"
JCEF_BUILD = "jcef-17e805a+cef-152.0.6+g708dc14+chromium-152.0.7977.83"
JCEF = [
    ("me/friwi/jcefmaven/152.0.6/jcefmaven-152.0.6.jar", "a166b9008da3252b9d77a88fce2cc7c877b37e5e"),
    (f"me/friwi/jcef-api/{JCEF_BUILD}/jcef-api-{JCEF_BUILD}.jar", "bc5eb41a96043102202a64852cb50fdfddc97f55"),
]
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


def maven_path(name):
    group, artifact, version = name.split(":")[:3]
    return f"{group.replace('.', '/')}/{artifact}/{version}/{artifact}-{version}.jar"


def fabric_jar(name, sha1=None):
    path = maven_path(name)
    return fetch(FABRIC + path, LIBS / path, sha1 or get(FABRIC + path + ".sha1").decode().split()[0])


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


def wanted(lib):
    """Mojang's rules: whether this library is used on this OS."""
    ok = not lib.get("rules")
    for rule in lib.get("rules", []):
        name = rule.get("os", {}).get("name")
        if name in (None, "osx" if OS == "mac" else OS):
            ok = rule["action"] == "allow"
    return ok


def setup_classpath(mc):
    entry = next((v for v in get_json(MANIFEST)["versions"] if v["id"] == mc), None)
    if entry is None:
        raise SystemExit(f"unknown Minecraft version {mc}")
    meta = get_json(entry["url"])
    print(f"Minecraft {mc}: client and libraries", flush=True)
    client = meta["downloads"]["client"]
    jobs = [(client["url"], LIBS / f"minecraft-{mc}-client.jar", client["sha1"])]
    for lib in meta["libraries"]:
        art = lib.get("downloads", {}).get("artifact")
        if art and wanted(lib) and ":natives-" not in lib["name"]:
            jobs.append((art["url"], LIBS / art["path"], art["sha1"]))
    with ThreadPoolExecutor(8) as pool:
        jars = list(pool.map(lambda j: fetch(*j), jobs))

    print(f"Fabric loader {LOADER} and Fabric API", flush=True)
    loader = get_json(f"https://meta.fabricmc.net/v2/versions/loader/{mc}/{LOADER}")
    # Chromium for MeTube's full videos: only its classes, to compile against (see youtube/EmbedFiles.java).
    for path, sha1 in JCEF:
        jars.append(fetch(CENTRAL + path.replace("+", "%2B"), LIBS / path, sha1))
    jars.append(fabric_jar(loader["loader"]["maven"]))
    for lib in loader["launcherMeta"]["libraries"]["common"]:
        jars.append(fabric_jar(lib["name"], lib.get("sha1")))

    # Fabric API is one jar with its modules inside; javac needs them unpacked.
    listing = get(FABRIC + "net/fabricmc/fabric-api/fabric-api/maven-metadata.xml").decode()
    versions = [s.split("</version>")[0] for s in listing.split("<version>")[1:]]
    api = [v for v in versions if v.endswith("+" + mc)][-1]
    out = LIBS / f"fabric-api-{api}"
    out.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(io.BytesIO(fabric_jar(f"net.fabricmc.fabric-api:fabric-api:{api}").read_bytes())) as z:
        for n in z.namelist():
            if n.startswith("META-INF/jars/") and n.endswith(".jar"):
                dest = out / Path(n).name
                dest.write_bytes(z.read(n))
                jars.append(dest)

    cp = ROOT / ("classpath.txt" if mc == "26.3" else f"classpath-{mc}.txt")
    cp.write_text(os.pathsep.join(str(j) for j in dict.fromkeys(jars)), encoding="utf-8")
    print(f"wrote {cp.name}: {len(jars)} jars, Fabric API {api}")


if __name__ == "__main__":
    LIBS.mkdir(exist_ok=True)
    setup_jdk()
    setup_classpath(sys.argv[1] if len(sys.argv) > 1 else "26.3")

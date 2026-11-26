"""Check the local Notify Interconnect demo pair before device testing."""

import argparse
import json
import os
import re
import subprocess
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

PACKAGE = "com.xiaomi.xms.wearable.demo"


def manifest_tree(dump):
    """Read element nesting and string attributes from aapt dump xmltree."""
    root = ET.Element("root")
    stack = [(-1, root)]
    for line in dump.splitlines():
        stripped = line.lstrip()
        depth = len(line) - len(stripped)
        if stripped.startswith("E: "):
            while stack[-1][0] >= depth:
                stack.pop()
            element = ET.SubElement(stack[-1][1], stripped.split()[1])
            stack.append((depth, element))
        elif stripped.startswith("A: "):
            match = re.match(r'A: ([\w:.-]+)(?:\(0x[\da-fA-F]+\))?="([^"]*)"', stripped)
            if match:
                stack[-1][1].set(*match.groups())
    return root


def check_android(dump):
    manifest = manifest_tree(dump).find("manifest")
    if manifest is None or manifest.get("package") != PACKAGE:
        raise ValueError("Unexpected Android package")
    if not any(node.get("android:name") == "com.mc.xiaomi1"
               for node in manifest.findall("queries/package")):
        raise ValueError("Notify missing from package visibility queries")
    for node in manifest:
        if node.tag.startswith("uses-permission") and node.get("android:name") == "android.permission.INTERNET":
            raise ValueError("APK requests INTERNET")


def check_watch(path):
    with zipfile.ZipFile(path) as archive:
        manifest = json.loads(archive.read("manifest.json"))
        if manifest["package"] != PACKAGE:
            raise ValueError("Unexpected watch package")
        if not any(f["name"] == "system.interconnect" for f in manifest["features"]):
            raise ValueError("Missing system.interconnect")
        for name in ("app.jsc", "pages/index/index.jsc"):
            if not archive.read(name):
                raise ValueError(f"Empty bytecode: {name}")
        if any(name.endswith(".js") for name in archive.namelist()):
            raise ValueError("Unexpected JavaScript sources in demo")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("apk", type=Path)
    parser.add_argument("rpk", type=Path)
    parser.add_argument("--build-tools", type=Path, required=True)
    args = parser.parse_args()
    windows = os.name == "nt"
    signer = args.build_tools / ("apksigner.bat" if windows else "apksigner")
    aapt = args.build_tools / ("aapt.exe" if windows else "aapt")
    try:
        subprocess.run([signer, "verify", args.apk], check=True)
        dump = subprocess.check_output([aapt, "dump", "xmltree", args.apk, "AndroidManifest.xml"],
                                       encoding="utf-8")
        check_android(dump)
        check_watch(args.rpk)
    except (OSError, ValueError, KeyError, TypeError, zipfile.BadZipFile, subprocess.CalledProcessError) as exc:
        parser.exit(1, f"Demo check failed: {exc}\n")
    print("Notify demo APK and RPK passed static checks.")


if __name__ == "__main__":
    main()

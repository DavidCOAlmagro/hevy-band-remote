"""Comprueba que no se suben claves, binarios ni logs, que no se pide red y que los enlaces locales existen."""
import re
import subprocess
import sys
from pathlib import Path
from urllib.parse import unquote

ROOT = Path(__file__).resolve().parent.parent
FORBIDDEN = {".jks", ".keystore", ".p12", ".pem", ".aar", ".apk", ".aab", ".rpk", ".log"}
NETWORK = {
    "AndroidManifest.xml": ("android.permission.INTERNET",),
    "manifest.json": ("system.fetch", "system.request", "system.uploadtask"),
}
KEY_BLOCK = re.compile(r"-----BEGIN [A-Z ]*PRIVATE KEY-----")


def tracked_files():
    out = subprocess.run(["git", "ls-files", "-z"], cwd=ROOT, capture_output=True, check=True).stdout
    return [ROOT / name for name in out.decode("utf-8").split("\0") if name]


def main():
    errors = []
    for file in tracked_files():
        if not file.exists():
            continue
        name = file.relative_to(ROOT).as_posix()
        if file.suffix.lower() in FORBIDDEN or file.name == "local.properties":
            errors.append(f"{name}: tipo de archivo prohibido")
            continue
        try:
            text = file.read_text(encoding="utf-8")
        except UnicodeDecodeError:
            continue
        if KEY_BLOCK.search(text):
            errors.append(f"{name}: contiene una clave privada")
        for word in NETWORK.get(file.name, ()):
            if word in text:
                errors.append(f"{name}: declara {word} (ADR-0003)")
        if file.suffix == ".md":
            for link in re.findall(r"\]\(([^)#\s]+)[^)]*\)", text):
                if "://" not in link and not (file.parent / unquote(link)).exists():
                    errors.append(f"{name}: enlace roto {link}")
    print("\n".join(errors) or "Repositorio correcto")
    return 1 if errors else 0


if __name__ == "__main__":
    sys.exit(main())

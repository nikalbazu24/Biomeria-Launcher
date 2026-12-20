#!/usr/bin/env python3
"""Validate the isolated ShulkDS integration artifact; no nested APK is permitted."""
import hashlib
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile

UPSTREAM_SHA256 = "692a2ca381fb7912d2897bacab6cf81521c22a665bb73c0b222a0b60ea6ecb1e"
REQUIRED = {
    "lib/arm64-v8a/libhorizon_android.so",
    "lib/arm64-v8a/libc++_shared.so",
    "lib/arm64-v8a/libstarling_java.so",
    "lib/arm64-v8a/libstarling_javac.so",
    "assets/prepare-kit.zip",
    "assets/lowbudget.zip",
    "assets/StarlingVisuals.zip",
}
NOTICES = {
    "assets/shulkds/LICENSE",
    "assets/shulkds/THIRD_PARTY_NOTICES.md",
    "assets/shulkds/licenses/LGPL-3.0.txt",
    "assets/shulkds/licenses/GPL-3.0.txt",
    "assets/shulkds/licenses/create-MIT.txt",
    "assets/shulkds/licenses/iris-features-MIT.txt",
}

BRIDGE = {
    "StarlingActivity": ("onImeHeight", "onPointerCaptureLost", "onStorage",
                         "onClamshellHingeAngle", "onScreenPowerChanged"),
    "SecondaryDisplay": ("onSurfaceReady", "onSurfaceDestroyed", "onImeActive",
                         "onSecondaryImeHeight", "onTouch"),
    "TextMirror": ("onMirrorEdit", "onMirrorAction", "onMirrorKey", "onMirrorDismissed"),
    "DiagnosticsActivity": ("makeReport",),
}
EXPORTS = {"starling_on_create"} | {
    f"Java_io_github_juanluci_starling_{cls}_{method}"
    for cls, methods in BRIDGE.items() for method in methods
}


def check_exports(symbols):
    missing = EXPORTS - set(symbols)
    if missing:
        raise ValueError("Missing ShulkDS exports: " + ", ".join(sorted(missing)))


def verify_bridge(apk):
    with ZipFile(apk) as package, tempfile.TemporaryDirectory() as folder:
        library = Path(folder) / "libhorizon_android.so"
        with package.open("lib/arm64-v8a/libhorizon_android.so") as src, library.open("wb") as dst:
            shutil.copyfileobj(src, dst)
        output = subprocess.check_output(["nm", "-D", "--defined-only", str(library)], text=True)
        check_exports(line.split()[-1].split("@")[0] for line in output.splitlines() if line.strip())


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as stream:
        for chunk in iter(lambda: stream.read(65536), b""):
            digest.update(chunk)
    return digest.hexdigest()

def verify(apk, upstream, expected_hash=UPSTREAM_SHA256):
    if sha256(upstream) != expected_hash:
        raise ValueError("The upstream ShulkDS APK does not match the pinned SHA-256")
    with ZipFile(apk) as package, ZipFile(upstream) as engine:
        files = package.namelist()
        upstream_files = engine.namelist()
        expected = {
            name for name in upstream_files
            if not name.endswith("/") and
            (name.startswith("assets/") or
             (name.startswith("lib/arm64-v8a/") and name.endswith(".so")))
        }
        if not REQUIRED <= expected:
            raise ValueError("Missing required files in the pinned upstream runtime")
        for name in expected | NOTICES:
            if files.count(name) != 1:
                raise ValueError(f"Missing or duplicate integrated ShulkDS file: {name}")
        for name in expected:
            if upstream_files.count(name) != 1:
                raise ValueError(f"Duplicate upstream entry: {name}")
            with engine.open(name) as original, package.open(name) as bundled:
                for chunk in iter(lambda: original.read(65536), b""):
                    if bundled.read(len(chunk)) != chunk:
                        raise ValueError(f"Integrated ShulkDS file differs: {name}")
                if bundled.read(1):
                    raise ValueError(f"Unexpected trailing bytes: {name}")
        if any(name.lower().endswith(".apk") for name in files):
            raise ValueError("A nested APK was found; only the engine should be integrated")

if __name__ == "__main__":
    verify(*sys.argv[1:])
    verify_bridge(sys.argv[1])
    print(f"Pinned ShulkDS ARM64 libraries, {len(EXPORTS)} native exports, assets and license notices verified.")

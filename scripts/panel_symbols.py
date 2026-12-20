"""Build a small lookup table for the Java panel, without downloading game jars.
Source: FabricMC/intermediary (CC0), official -> intermediary, Tiny v2.
"""
import concurrent.futures
import hashlib
import io
from pathlib import Path
import sys
import time
import urllib.request
from zipfile import ZipFile

VERSIONS = ["1.21." + str(p) for p in range(11, 0, -1)] + [
    "1.21", "1.20.6", "1.20.5", "1.20.4", "1.20.3", "1.20.2",
    "1.20.1", "1.20", "1.19.4", "1.19.2", "1.18.2",
]
CLASSES = """310 1657 1661 1703 1713 1735 1799 2561 1297 636 1937 4538 6880 5321 2338
2338$class_2339 2806 2902$class_2903 2791 1922 2680 3620 2378 7923 5218 642 1714 1723
1707 465 437 1720 1733 1722 1716 1792 2960 2596 742 638 284 166 1728""".split()
FIELDS = """1724 1687 1755 1761 7498 7512 7761 7763 7545 7790 7794 7795 41178
12803 13202 13200 16008 16019 16011 3761 24188 11142""".split()
METHODS = """1551 1576 1558 1592 7677 34255 7960 7964 7947 7909 31548 2906 7325 23317
23318 23321 36454 61496 10221 27983 29177 8532 23753 40230 10103 8402 12005 8320
26205 27050 17577 25419 25440 17388 17363 17364 17365 2935 2857 12121 24828""".split()
WANTED = {f"net/minecraft/class_{n}" for n in CLASSES} | {
    f"field_{n}" for n in FIELDS} | {f"method_{n}" for n in METHODS}


def parse(data):
    table = {}
    lines = data.decode().splitlines()
    if lines[0].split("\t")[:5] != ["tiny", "2", "0", "official", "intermediary"]:
        raise ValueError("unexpected Tiny namespaces")
    for line in lines[1:]:
        parts = line.split("\t")
        name = parts[-1]
        if name not in WANTED:
            continue
        if parts[0] == "c":
            key = "c" + name.split("class_", 1)[1]
        elif parts[:2] in (["", "m"], ["", "f"]):
            key = parts[1] + name.split("_")[1]
        else:
            continue
        table.setdefault(key, parts[-2].replace("/", "."))
    return table


def build(version):
    source = f"https://maven.fabricmc.net/net/fabricmc/intermediary/{version}/intermediary-{version}-v2.jar"
    for retry in range(3):
        try:
            with urllib.request.urlopen(source, timeout=30) as response:
                data = response.read(4_000_000)
            with ZipFile(io.BytesIO(data)) as archive:
                table = parse(archive.read("mappings/mappings.tiny"))
            break
        except OSError:
            if retry == 2:
                raise
            time.sleep(2 ** retry)
    keys = {"c"+x for x in CLASSES} | {"m"+x for x in METHODS} | {"f"+x for x in FIELDS}
    print(version, hashlib.sha256(data).hexdigest(), "absent", sorted(keys - table.keys()))
    return version, table


if __name__ == "__main__":
    output = Path(sys.argv[1])
    output.mkdir(parents=True, exist_ok=True)
    with concurrent.futures.ThreadPoolExecutor(max_workers=4) as pool:
        for version, table in pool.map(build, VERSIONS):
            (output / (version + ".properties")).write_text(
                "".join(f"{key}={value}\n" for key, value in sorted(table.items())))

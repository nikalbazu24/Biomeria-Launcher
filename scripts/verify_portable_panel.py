"""Exercise the packaged panel on a JVM and check every supported symbol table."""
import io
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile
from panel_symbols import VERSIONS

REQUIRED = """
c310 c1657 c1799 c1661 c1703 c1713 c1297 c465 c1714 c1707 c1720 c437 c1735 c2561 c636
c1937 c5321 c6880 c2338 c2338$class_2339 c4538 c638 c2806 c2902$class_2903 c3620 c5218
c2791 c1922 c2680 c642 c2378
f1724 f1687 f1755 f1761 f7498 f7512 f7761 f7763 f7545 f7790 f7794 f7795 f12803
f13202 f13200 f16008 f16019 f16011 f3761 f24188
m1551 m1576 m1558 m1592 m17388 m17577 m25419 m25440 m7677 m34255 m7960 m7964 m7947
m31548 m2906 m7325 m23317 m23318 m23321 m36454 m27983 m29177 m8532 m40230 m10103
m23753 m8402 m12005 m8320 m26205 m27050 m7909 m10221
""".split()


def verify(path):
    with ZipFile(path) as apk:
        agent = apk.read("assets/dualscreen/biomeria-panel.jar")
        with ZipFile(io.BytesIO(apk.read("assets/dualscreen/biomeria-dual-screen.jar"))) as mod:
            assert "fabric.mod.json" in mod.namelist()
            assert b"Premain-Class" not in mod.read("META-INF/MANIFEST.MF")
    with ZipFile(io.BytesIO(agent)) as jar:
        assert not any("mixin/" in n or n.endswith("fabric.mod.json") for n in jar.namelist())
        assert b"Premain-Class: com.biomeria.dualscreen.PanelAgent" in jar.read("META-INF/MANIFEST.MF")
        for v in VERSIONS + ["neo-1.21.4"]:
            data = jar.read("panel/" + v + ".properties").decode().splitlines()
            table = dict(line.split("=", 1) for line in data if "=" in line)
            missing = [key for key in REQUIRED if not table.get(key)]
            assert not missing, (v, missing)
            assert ("f11142" in table or {"c7923", "f41178"} <= table.keys()), v
    with tempfile.TemporaryDirectory() as directory:
        file = Path(directory) / "test panel.jar"
        file.write_bytes(agent)
        for mode, version in [("vanilla", v) for v in VERSIONS] + [("intermediary", "1.18.2"), ("neoforge", "1.21.4")]:
            result = subprocess.run(["java", f"-javaagent:{file}", f"-Dbiomeria.panel.namespace={mode}",
                                     f"-Dbiomeria.panel.version={version}", f"-Dbiomeria.dualscreen.session={directory}",
                                     "-version"], capture_output=True, text=True, timeout=10, check=True)
            assert "[BIOMERIA]" not in result.stderr, result.stderr
    print("Portable panel: 22 Vanilla tables, NeoForge 1.21.4, intermediary mode and original Fabric mod verified.")


if __name__ == "__main__":
    verify(sys.argv[1])

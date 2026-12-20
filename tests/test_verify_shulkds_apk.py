import sys
import tempfile
import unittest
from pathlib import Path
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from verify_shulkds_apk import REQUIRED, NOTICES, EXPORTS, check_exports, sha256, verify


class VerifyShulkDSApkTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        self.upstream = Path(self.temp.name) / "upstream.apk"
        self.package = Path(self.temp.name) / "biomeria.apk"
        self.engine = {name: name.encode() for name in REQUIRED}
        self.engine["assets/diagnostic-fonts/Geist.ttf"] = b"font"
        self.write(self.upstream, self.engine)
        self.bundled = dict(self.engine)
        self.bundled.update({name: b"notice" for name in NOTICES})
        self.hash = sha256(self.upstream)

    @staticmethod
    def write(path, entries):
        with ZipFile(path, "w") as archive:
            for name, contents in entries.items():
                archive.writestr(name, contents)

    def check(self):
        self.write(self.package, self.bundled)
        verify(self.package, self.upstream, self.hash)

    def test_verified_complete_payload(self):
        self.check()

    def test_modified_library_rejected(self):
        self.bundled["lib/arm64-v8a/libhorizon_android.so"] = b"different"
        with self.assertRaisesRegex(ValueError, "differs"):
            self.check()

    def test_missing_license_rejected(self):
        del self.bundled["assets/shulkds/LICENSE"]
        with self.assertRaisesRegex(ValueError, "Missing"):
            self.check()

    def test_missing_secondary_asset_rejected(self):
        del self.bundled["assets/diagnostic-fonts/Geist.ttf"]
        with self.assertRaisesRegex(ValueError, "Missing"):
            self.check()

    def test_unpinned_source_rejected(self):
        self.hash = "0" * 64
        with self.assertRaisesRegex(ValueError, "SHA-256"):
            self.check()

    def test_bridge_requires_touch_hinge_and_activity_entry_point(self):
        check_exports(EXPORTS | {"extra"})
        for suffix in ("SecondaryDisplay_onTouch", "StarlingActivity_onClamshellHingeAngle", "starling_on_create"):
            with self.subTest(suffix=suffix), self.assertRaisesRegex(ValueError, suffix):
                check_exports(name for name in EXPORTS if not name.endswith(suffix))

    def test_nested_apk_rejected(self):
        self.bundled["assets/shulkds.apk"] = b"nested"
        with self.assertRaisesRegex(ValueError, "nested APK"):
            self.check()

if __name__ == "__main__":
    unittest.main()

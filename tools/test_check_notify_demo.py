import json
import tempfile
import unittest
import zipfile
from pathlib import Path

from check_notify_demo import PACKAGE, check_android, check_watch

DUMP = f"""  E: manifest
    A: package="{PACKAGE}"
    E: queries
      E: package
        A: android:name(0x01010003)="com.mc.xiaomi1"
"""


class DemoChecks(unittest.TestCase):
    def test_android(self):
        check_android(DUMP)
        for invalid in (DUMP.replace(PACKAGE, "other"), DUMP.replace("queries", "application"),
                        DUMP + '    E: uses-permission-sdk-23\n      A: android:name="android.permission.INTERNET"'):
            with self.subTest(invalid=invalid), self.assertRaises(ValueError):
                check_android(invalid)

    def test_watch(self):
        with tempfile.TemporaryDirectory() as folder:
            path = Path(folder) / "test.rpk"
            for package, feature, code, source in (
                (PACKAGE, "system.interconnect", b"ok", False),
                ("other", "system.interconnect", b"ok", False),
                (PACKAGE, "other", b"ok", False),
                (PACKAGE, "system.interconnect", b"", False),
                (PACKAGE, "system.interconnect", b"ok", True),
            ):
                with self.subTest(package=package, feature=feature, code=code, source=source):
                    with zipfile.ZipFile(path, "w") as z:
                        z.writestr("manifest.json", json.dumps({"package": package, "features": [{"name": feature}]}))
                        z.writestr("app.jsc", code)
                        z.writestr("pages/index/index.jsc", code)
                        if source:
                            z.writestr("app.js", "source")
                    if package == PACKAGE and feature == "system.interconnect" and code and not source:
                        check_watch(path)
                    else:
                        with self.assertRaises(ValueError):
                            check_watch(path)


if __name__ == "__main__":
    unittest.main()

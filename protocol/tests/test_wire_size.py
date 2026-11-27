import io
import json
import shutil
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import patch

from tools import check_protocol


class WireSizeTest(unittest.TestCase):
    def test_multibyte_state_boundary(self):
        source = check_protocol.BASE
        state = json.loads((source / "examples/ok-state-set.json").read_bytes())
        state["exercise"] = "Flexión"
        state["padding"] = ""
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            shutil.copytree(source / "schema", root / "schema")
            (root / "examples").mkdir()
            probe = root / "examples/ok-state.json"
            for size, expected in [(1023, 0), (1024, 0), (1025, 1)]:
                with self.subTest(size=size):
                    state["padding"] = ""
                    prefix_size = len(json.dumps(state, ensure_ascii=False).encode("utf-8"))
                    state["padding"] = "x" * (size - prefix_size)
                    payload = json.dumps(state, ensure_ascii=False).encode("utf-8")
                    self.assertEqual(len(payload), size)
                    self.assertLess(len(payload.decode("utf-8")), size)
                    probe.write_bytes(payload)
                    output = io.StringIO()
                    with patch.object(check_protocol, "BASE", root), redirect_stdout(output):
                        result = check_protocol.main()
                    self.assertEqual(result, expected, output.getvalue())
                    if expected:
                        self.assertIn("supera 1024 bytes", output.getvalue())

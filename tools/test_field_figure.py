import html
import tempfile
import unittest
from pathlib import Path

from tools.field_figure import export_figure


class FigureExportTest(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.out = str(Path(folder.name) / "one.html")
        self.source = '<script>const label = "a & b"</script>\n<p>× &lt;α&gt;</p>'
        frame = f'<iframe data-field-figure="1" srcdoc="{html.escape(self.source)}"></iframe>'
        self.event = {"name": "set-output", "channel": "chart", "payload": {"value": frame}}

    def test_preserves_document_and_refuses_overwrite(self):
        clear = {"name": "output-control", "payload": {"action": "clear-all", "except": ["chart"]}}
        report = export_figure([self.event, clear], "chart", self.out)
        self.assertEqual(report["bytes"], len(self.source.encode()))
        self.assertEqual(Path(self.out).read_bytes(), self.source.encode())
        with self.assertRaises(FileExistsError):
            export_figure([self.event], "chart", self.out)

    def test_replaced_or_cleared_figure_cannot_be_exported(self):
        for replacement in [
            {"name": "output-control", "channel": "chart", "payload": {"action": "clear"}},
            {"name": "output-control", "payload": {"action": "clear-all"}},
            {"name": "set-output", "channel": "chart", "payload": {"value": "new"}},
        ]:
            with self.assertRaises(ValueError):
                export_figure([self.event, replacement], "chart", self.out)
        self.assertFalse(Path(self.out).exists())

"""Export one portable output captured in the current backdoor session."""

from hashlib import sha256
from html.parser import HTMLParser
from pathlib import Path


class _FigureFrame(HTMLParser):
    document: str | None = None

    def handle_starttag(self, tag, attrs):
        fields = dict(attrs)
        if tag == "iframe" and fields.get("data-field-figure") == "1":
            if self.document is not None:
                raise ValueError("Multiple figures in one channel")
            self.document = fields.get("srcdoc")


def export_figure(events: list[dict], channel: str, path: str, *, overwrite: bool = False) -> dict:
    """Read the latest effective panel, including clear-all messages without a channel."""
    target = Path(path).expanduser()
    if target.suffix.lower() != ".html":
        raise ValueError("A figure path must end in .html")
    frame = _FigureFrame()
    for event in reversed(events):
        payload = event["payload"]
        if event["name"] == "output-control":
            action = payload.get("action")
            if action == "clear-all" and channel not in {"nested", "ai-chat", *payload.get("except", [])}:
                break
            if action == "clear" and event.get("channel") == channel:
                break
        if event["name"] == "set-output" and event.get("channel") == channel:
            frame.feed(payload["value"])
            frame.close()
            break
    if not frame.document:
        raise ValueError(f"No portable figure on {channel!r}. Run showFigure in this session first.")
    content = frame.document.encode("utf-8")
    target.parent.mkdir(parents=True, exist_ok=True)
    with target.open("wb" if overwrite else "xb") as stream:
        stream.write(content)
    return {"path": str(target.resolve()), "channel": channel, "bytes": len(content),
            "sha256": sha256(content).hexdigest()}

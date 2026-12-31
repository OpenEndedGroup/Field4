"""Contact sheets: images in a labelled grid, for looking at many at once."""

from PIL import Image, ImageDraw, ImageFont


def compose(items, cols, cell=220, open_image=Image.open) -> Image.Image:
    """items: [(image path, label)]. A missing or unreadable image leaves its cell empty but labelled."""
    items = list(items)
    rows = (len(items) + cols - 1) // cols
    ch = int(cell * 0.78)
    out = Image.new("RGB", (cols * cell, rows * (ch + 14)), (20, 20, 20))
    draw = ImageDraw.Draw(out)
    font = ImageFont.load_default(size=12)
    for k, (path, label) in enumerate(items):
        x, y = (k % cols) * cell, (k // cols) * (ch + 14)
        try:
            im = open_image(path).convert("RGB")
            im.thumbnail((cell - 4, ch - 4))
            out.paste(im, (x + (cell - im.width) // 2, y + (ch - im.height) // 2))
        except OSError:
            pass
        while len(label) > 1 and draw.textlength(label, font=font) > cell - 6:  # keep the end, where names differ
            label = "…" + label.lstrip("…")[1:]
        draw.text((x + 3, y + ch), label, fill=(0, 229, 255), font=font)
    return out

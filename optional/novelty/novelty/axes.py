"""What novelty can measure: axis names and how to say them. No torch, so a command can check names quickly."""

# axis name -> (label, low phrase, high phrase)
AXES: dict[str, tuple[str, str, str]] = {}


def _ax(name, label, low, high):
    AXES[name] = (label, low, high)


_ax("raw.lum", "mean luminance", "darker", "brighter")
_ax("raw.contrast", "luminance std", "lower contrast", "higher contrast")
_ax("raw.p01", "1st pct luminance", "deeper blacks", "lifted blacks")
_ax("raw.p50", "median luminance", "darker midtones", "brighter midtones")
_ax("raw.p99", "99th pct luminance", "dimmer highlights", "brighter highlights")
_ax("raw.range", "dynamic range (p99-p01)", "compressed range", "wider range")
_ax("raw.dark", "fraction near black", "less black", "more black")
_ax("raw.clip", "fraction near white", "fewer blown highlights", "more blown highlights")
_ax("raw.flat", "fraction at the median colour", "less flat field", "more flat field")
_ax("raw.sat", "mean saturation", "more muted", "more saturated")
_ax("raw.colorful", "colourfulness", "less colourful", "more colourful")
_ax("raw.hue_spread", "hue spread", "fewer hues", "more hues")
_ax("raw.warmth", "warmth (R-B)", "cooler", "warmer")
_ax("raw.tint", "tint (G-magenta)", "more magenta", "greener")
_ax("raw.entropy", "luminance entropy", "fewer tones", "more tones")
_ax("raw.edge", "edge energy (raw)", "softer", "crisper")
_ax("norm.entropy", "entropy (levels-normalised)", "fewer tones", "more tones")
_ax("norm.edge", "edge density", "smoother", "denser")
_ax("norm.fine", "fine-detail energy", "less fine detail", "more fine detail")
_ax("norm.slope", "spectral slope", "smoother falloff", "flatter spectrum (noisier)")
_ax("norm.compress", "PNG compressed size", "more compressible", "less compressible")
_ax("norm.aniso", "orientation coherence", "more isotropic", "more directional")
_ax("norm.vertical", "vertical-structure fraction", "more horizontal", "more vertical")
_ax("norm.sym_lr", "left/right symmetry", "less mirror-symmetric", "more mirror-symmetric")
_ax("norm.sym_tb", "top/bottom symmetry", "less flip-symmetric", "more flip-symmetric")
_ax("norm.coverage", "foreground coverage", "sparser", "fuller")
_ax("norm.clump", "clumpiness", "more even", "clumpier")
_ax("norm.spread", "fraction of frame with structure", "more concentrated", "more spread out")
_ax("norm.fractal", "box-counting dimension", "simpler outlines", "more intricate outlines")
_ax("norm.blobs", "log blob count", "fewer pieces", "more pieces")
_ax("norm.blob_size", "largest blob fraction", "more fragmented", "one dominant mass")
_ax("norm.center", "centre/edge density ratio", "weighted to the edges", "weighted to the centre")
_ax("norm.grain", "finest-scale energy ratio", "less grainy", "grainier")
REGIONS = {"left": "on the left", "hmid": "in the middle column", "right": "on the right",
           "top": "at the top", "vmid": "in the middle band", "bottom": "at the bottom"}
for r, where in REGIONS.items():
    _ax(f"edge.{r}", f"edge density {r}", f"smoother {where}", f"denser {where}")
    _ax(f"cover.{r}", f"coverage {r}", f"sparser {where}", f"fuller {where}")
    _ax(f"lum.{r}", f"luminance {r}", f"darker {where}", f"brighter {where}")
    _ax(f"sat.{r}", f"saturation {r}", f"more muted {where}", f"more saturated {where}")
_ax("boring.blank", "blank-ness", "has content", "blank")
_ax("boring.noise", "noise-likeness", "structured", "noise-like")
_ax("boring.stripes", "stripe-likeness", "not stripes", "stripes")
_ax("boring", "boring (max of the three)", "less boring", "more boring")
_ax("aspect", "aspect ratio w/h", "taller", "wider")

# ---------------------------------------------------------------- embedding spaces
SPACES = ("palette", "lpips", "clip", "dino", "dino_norm")  # cheapest first; "stats" is made from the axes
COSINE = {"clip", "dino", "dino_norm", "palette"}  # the rest: lpips is squared L2, stats is L2
K_NOVELTY = 5


def reference_space(axis: str) -> str | None:
    """The space behind nov.<space> or front.<space>; None for any other axis."""
    kind, _, space = axis.partition(".")
    return space if kind in ("nov", "front") and space else None


def reference_meaning(axis: str) -> tuple[str, str, str]:
    s = reference_space(axis)
    if axis.startswith("nov."):
        return f"novelty in {s} (mean dist to {K_NOVELTY} nearest)", f"closer to other images in {s}", f"further from other images in {s}"
    return f"frontier in {s} (dist to nearest image from an earlier batch)", f"closer to earlier images in {s}", f"further from earlier images in {s}"


# axes that make up the "stats" embedding space (structure + levels/colour, z-scored)
STATS_SPACE_AXES = [a for a in AXES if not a.startswith("boring") and a != "aspect"]

"""Handcrafted image measurements, batched in torch.

Two families:
  raw.*   levels, contrast, colour — measured on the image as it is.
  norm.*  structure — measured on a levels-normalised luminance copy (1st..99th percentile
          stretched to 0..1), so structure is not confounded with exposure. Dark particle renders
          have most of their structure in the bottom few percent of the range.
Regional axes (thirds) let a target say "denser on the right".
"""

import io
import math

import numpy as np
import torch
import torch.nn.functional as F
from PIL import Image
from scipy import ndimage

S = 256  # working resolution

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


def _sobel(y):
    kx = torch.tensor([[-1, 0, 1], [-2, 0, 2], [-1, 0, 1]], dtype=y.dtype, device=y.device).view(1, 1, 3, 3) / 8
    gx = F.conv2d(F.pad(y, (1, 1, 1, 1), mode="replicate"), kx)
    gy = F.conv2d(F.pad(y, (1, 1, 1, 1), mode="replicate"), kx.transpose(2, 3))
    return gx, gy


def _blur(y, k=5, sigma=1.2):
    ax = torch.arange(k, dtype=y.dtype, device=y.device) - (k - 1) / 2
    g = torch.exp(-(ax**2) / (2 * sigma**2))
    g = g / g.sum()
    y = F.conv2d(F.pad(y, (k // 2, k // 2, 0, 0), mode="replicate"), g.view(1, 1, 1, k))
    return F.conv2d(F.pad(y, (0, 0, k // 2, k // 2), mode="replicate"), g.view(1, 1, k, 1))


def _quantile(x, q):
    # x: (B, N) -> (B,)
    return torch.quantile(x, q, dim=1)


def _entropy(x, bins=64):
    # x (B,N) in [0,1]
    idx = (x.clamp(0, 1) * (bins - 1)).round().long()
    h = torch.zeros(x.shape[0], bins, device=x.device).scatter_add_(1, idx, torch.ones_like(x))
    p = h / h.sum(1, keepdim=True)
    return -(p * torch.log2(p.clamp_min(1e-12))).sum(1) / math.log2(bins)


def _regions(m):
    # m: (B,1,H,W) -> dict region -> (B,)
    B, _, H, W = m.shape
    t = W // 3
    v = H // 3
    return {
        "left": m[..., :, :t].mean((1, 2, 3)), "hmid": m[..., :, t:2 * t].mean((1, 2, 3)),
        "right": m[..., :, 2 * t:].mean((1, 2, 3)), "top": m[..., :v, :].mean((1, 2, 3)),
        "vmid": m[..., v:2 * v, :].mean((1, 2, 3)), "bottom": m[..., 2 * v:, :].mean((1, 2, 3)),
    }


def levels_normalise(rgb):
    """rgb (B,3,H,W) in [0,1] -> normalised luminance (B,1,H,W), plus p01/p99."""
    y = (0.2126 * rgb[:, 0] + 0.7152 * rgb[:, 1] + 0.0722 * rgb[:, 2]).unsqueeze(1)
    flat = y.flatten(1)
    lo = _quantile(flat, 0.01)
    hi = _quantile(flat, 0.99)
    # floor the stretch: an all-black jpeg stretched to full range is pure block noise
    den = (hi - lo).clamp_min(0.04)
    yn = ((y - lo.view(-1, 1, 1, 1)) / den.view(-1, 1, 1, 1)).clamp(0, 1)
    return yn, lo, hi


def compute(rgb: torch.Tensor) -> list[dict]:
    """rgb: (B,3,S,S) float in [0,1] on any device. Returns one dict of floats per image."""
    B = rgb.shape[0]
    out = {}
    r, g, b = rgb[:, 0], rgb[:, 1], rgb[:, 2]
    y = (0.2126 * r + 0.7152 * g + 0.0722 * b).unsqueeze(1)
    yf = y.flatten(1)
    qs = torch.quantile(yf, torch.tensor([0.01, 0.5, 0.99], device=rgb.device), dim=1)
    out["raw.lum"] = yf.mean(1)
    out["raw.contrast"] = yf.std(1)
    out["raw.p01"], out["raw.p50"], out["raw.p99"] = qs[0], qs[1], qs[2]
    out["raw.range"] = qs[2] - qs[0]
    out["raw.dark"] = (yf < 0.04).float().mean(1)
    out["raw.clip"] = (yf > 0.96).float().mean(1)
    med = rgb.flatten(2).median(2).values  # (B,3)
    out["raw.flat"] = ((rgb - med.view(B, 3, 1, 1)).abs().amax(1) < 0.03).float().flatten(1).mean(1)

    mx = rgb.amax(1)
    mn = rgb.amin(1)
    sat = (mx - mn) / mx.clamp_min(1e-4)
    sat = torch.where(mx < 0.02, torch.zeros_like(sat), sat)
    out["raw.sat"] = sat.flatten(1).mean(1)
    rg = (r - g).flatten(1)
    yb = (0.5 * (r + g) - b).flatten(1)
    out["raw.colorful"] = torch.sqrt(rg.std(1) ** 2 + yb.std(1) ** 2) + 0.3 * torch.sqrt(rg.mean(1) ** 2 + yb.mean(1) ** 2)
    # hue via opponent angle, weighted by chroma
    a = (r - 0.5 * (g + b)).flatten(1)
    bb = (0.866 * (g - b)).flatten(1)
    chroma = torch.sqrt(a**2 + bb**2) + 1e-6
    w = chroma / chroma.sum(1, keepdim=True)
    cx = (w * a / chroma).sum(1)
    cy = (w * bb / chroma).sum(1)
    out["raw.hue_spread"] = 1 - torch.sqrt(cx**2 + cy**2)
    out["raw.warmth"] = (r - b).flatten(1).mean(1)
    out["raw.tint"] = (g - 0.5 * (r + b)).flatten(1).mean(1)
    out["raw.entropy"] = _entropy(yf)
    gx, gy = _sobel(y)
    out["raw.edge"] = torch.sqrt(gx**2 + gy**2).flatten(1).mean(1)

    # ---- normalised structure
    yn, _, _ = levels_normalise(rgb)
    ynf = yn.flatten(1)
    out["norm.entropy"] = _entropy(ynf)
    gx, gy = _sobel(yn)
    mag = torch.sqrt(gx**2 + gy**2)
    out["norm.edge"] = mag.flatten(1).mean(1)
    jxx = (gx * gx).flatten(1).sum(1)
    jyy = (gy * gy).flatten(1).sum(1)
    jxy = (gx * gy).flatten(1).sum(1)
    tr = jxx + jyy + 1e-8
    out["norm.aniso"] = torch.sqrt((jxx - jyy) ** 2 + 4 * jxy**2) / tr
    out["norm.vertical"] = jxx / tr  # horizontal gradient energy = vertical structures

    # spectrum
    z = yn[:, 0] - yn[:, 0].mean((1, 2), keepdim=True)
    win = torch.hann_window(S, device=rgb.device)
    z = z * win.view(1, S, 1) * win.view(1, 1, S)
    P = torch.fft.fftshift(torch.fft.fft2(z).abs() ** 2, dim=(-2, -1))
    fy = torch.arange(S, device=rgb.device) - S // 2
    rad = torch.sqrt(fy.view(-1, 1).float() ** 2 + fy.view(1, -1).float() ** 2).round().long().clamp(max=S // 2)
    nb = S // 2 + 1
    radial = torch.zeros(B, nb, device=rgb.device).scatter_add_(1, rad.flatten().expand(B, -1), P.flatten(1))
    counts = torch.bincount(rad.flatten(), minlength=nb).float().clamp_min(1)
    radial = radial / counts
    total = radial[:, 1:].sum(1) + 1e-12
    out["norm.fine"] = radial[:, S // 8:].sum(1) / total
    fr = torch.arange(4, S // 3, device=rgb.device).float()
    lx = torch.log(fr)
    ly = torch.log(radial[:, 4:S // 3] + 1e-12)
    lxm = lx - lx.mean()
    out["norm.slope"] = ((ly - ly.mean(1, keepdim=True)) * lxm).sum(1) / (lxm**2).sum()

    out["norm.sym_lr"] = _corr(yn, yn.flip(-1))
    out["norm.sym_tb"] = _corr(yn, yn.flip(-2))

    fg = (yn > 0.25).float()
    out["norm.coverage"] = fg.flatten(1).mean(1)
    cells = F.avg_pool2d(fg, 16)
    out["norm.clump"] = cells.flatten(1).std(1) / (cells.flatten(1).mean(1) + 0.02)
    ecell = F.avg_pool2d(mag, 32).flatten(1)
    out["norm.spread"] = (ecell > 0.25 * ecell.mean(1, keepdim=True) + 1e-4).float().mean(1)
    # box counting on the foreground boundary
    edge_mask = (F.max_pool2d(fg, 3, 1, 1) - (-F.max_pool2d(-fg, 3, 1, 1))).clamp(0, 1)
    sizes = [2, 4, 8, 16, 32]
    logs, logn = [], []
    for s in sizes:
        n = (F.max_pool2d(edge_mask, s) > 0).float().flatten(1).sum(1)
        logs.append(math.log(1 / s))
        logn.append(torch.log(n + 1))
    ls = torch.tensor(logs, device=rgb.device)
    ln = torch.stack(logn, 1)
    lsm = ls - ls.mean()
    out["norm.fractal"] = ((ln - ln.mean(1, keepdim=True)) * lsm).sum(1) / (lsm**2).sum()

    hh = torch.linspace(-1, 1, S, device=rgb.device)
    rr = torch.sqrt(hh.view(-1, 1) ** 2 + hh.view(1, -1) ** 2)
    inner = (rr < 0.5).float()
    m2 = mag[:, 0]
    out["norm.center"] = ((m2 * inner).sum((1, 2)) / inner.sum()) / ((m2 * (1 - inner)).sum((1, 2)) / (1 - inner).sum() + 1e-4)
    b1 = _blur(yn, 5, 1.0)
    b2 = _blur(b1, 9, 2.5)
    out["norm.grain"] = (yn - b1).abs().flatten(1).mean(1) / ((b1 - b2).abs().flatten(1).mean(1) + 1e-3)

    for k, v in _regions(mag).items():
        out[f"edge.{k}"] = v
    for k, v in _regions(fg).items():
        out[f"cover.{k}"] = v
    for k, v in _regions(y).items():
        out[f"lum.{k}"] = v
    for k, v in _regions(sat.unsqueeze(1)).items():
        out[f"sat.{k}"] = v

    # ---- boring detectors (heuristic gates in 0..1)
    sig = torch.sigmoid
    blank = torch.maximum(sig((0.02 - out["raw.range"]) / 0.005), sig((out["raw.flat"] - 0.985) / 0.004))
    noise = sig((out["norm.slope"] + 1.1) / 0.2) * sig((out["norm.fine"] - 0.25) / 0.05)
    stripes = sig((out["norm.aniso"] - 0.6) / 0.07) * sig((out["norm.spread"] - 0.7) / 0.08)
    out["boring.blank"] = blank
    out["boring.noise"] = noise
    out["boring.stripes"] = stripes
    out["boring"] = torch.maximum(blank, torch.maximum(noise, stripes))

    cpu = {k: v.float().cpu().numpy() for k, v in out.items()}
    # CPU-side measures: compressibility, blob counts
    yn8 = (yn[:, 0].cpu().numpy() * 255).astype(np.uint8)
    fgn = fg[:, 0].cpu().numpy() > 0.5
    comp, blobs, bsize = [], [], []
    for i in range(B):
        buf = io.BytesIO()
        Image.fromarray(yn8[i]).save(buf, format="PNG", optimize=False)
        comp.append(len(buf.getvalue()) / yn8[i].size)
        lab, n = ndimage.label(fgn[i])
        blobs.append(math.log1p(n))
        if n:
            sizes_ = np.bincount(lab.ravel())[1:]
            bsize.append(sizes_.max() / max(1, fgn[i].sum()))
        else:
            bsize.append(0.0)
    cpu["norm.compress"] = np.array(comp)
    cpu["norm.blobs"] = np.array(blobs)
    cpu["norm.blob_size"] = np.array(bsize)
    return [{k: float(cpu[k][i]) for k in cpu} for i in range(B)]


def _corr(a, b):
    a = a.flatten(1)
    b = b.flatten(1)
    a = a - a.mean(1, keepdim=True)
    b = b - b.mean(1, keepdim=True)
    return (a * b).sum(1) / (torch.sqrt((a * a).sum(1) * (b * b).sum(1)) + 1e-8)


def palette(rgb: torch.Tensor, bins=6) -> np.ndarray:
    """sqrt-histogram over a gamma-lifted RGB cube: a colour-only embedding (cosine-ready)."""
    B = rgb.shape[0]
    q = (rgb.clamp(0, 1).sqrt() * (bins - 1)).round().long()
    idx = (q[:, 0] * bins * bins + q[:, 1] * bins + q[:, 2]).flatten(1)
    h = torch.zeros(B, bins**3, device=rgb.device).scatter_add_(1, idx, torch.ones_like(idx, dtype=torch.float))
    h = torch.sqrt(h / h.sum(1, keepdim=True))
    return h.cpu().numpy().astype(np.float32)

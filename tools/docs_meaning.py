#!/usr/bin/env python3
"""What the docs are about: text embeddings for the docs map (``docs_link_graph.py --meaning``).

The link graph says how pages are connected and the code measure says which pages reach the same
source files. Neither says what a page is *about*. This module embeds the prose of every page and
the intent of every transcript, adds a ``similar`` edge kind from each to its nearest neighbours,
and reports where meaning and links disagree.

What it reads
-------------
* **Pages**: prose only, fences dropped, so the code measure and this one stay independent. Each
  page is cut at its headings into sections; a section longer than ``CHUNK_CHARS`` is cut again
  at paragraphs. Each section is embedded with the page title and its heading in front, and a
  page's vector is the length-weighted mean of its sections'.
* **Transcripts**: the ``description``, the box names and the comments in the box code: what
  the transcript is for, not the Kotlin it is written in.

Backends
--------
* ``lsa`` (the default): TF-IDF over the sections, reduced by a truncated SVD. It needs nothing
  beyond the ``docs`` group, downloads nothing and gives the same answer every run.
* A Hugging Face model id (``BAAI/bge-small-en-v1.5``, ``sentence-transformers/all-MiniLM-L6-v2``,
  ...): a sentence-embedding model through ``transformers``, which the optional ``track`` group
  installs (``uv run --project . --group docs --group track ...``). The model is downloaded once
  into the Hugging Face cache. Vectors are cached per section text under the output directory,
  so a rebuild embeds only what changed. It runs on the CPU (``AFIELD_MEANING_DEVICE`` picks
  another torch device) and refuses to cache a run that gave two different sections one vector.

Either way, a node's vector has the corpus mean taken away before cosines are taken: without it a
sentence model scores any two pages about 0.75 and a few general pages are nearest to everything.

What it cannot see
------------------
* Meaning, only text: two pages that explain one idea in different words come out closer under a
  model than under LSA, and neither knows whether the explanation is right.
* Anything in images, captures or the code a fence runs.
"""

from __future__ import annotations

import collections
import hashlib
import math
import os
import re
from dataclasses import dataclass
from pathlib import Path
from typing import Any, Callable

CHUNK_CHARS = 2000
NEIGHBOURS = 5          # ``similar`` edges drawn from each node, before the floor
FLOOR_PERCENTILE = 97   # a pair must also beat this percentile of every pair's similarity
SECTION_NEIGHBOURS = 8  # pages looked at to say which section a page reads like
LSA_DIMENSIONS = 160

HEADING_RE = re.compile(r"^(?P<hashes>#{1,4})\s+(?P<title>.+?)\s*(?:\{[^}]*\})?\s*$", re.M)
MD_LINK_RE = re.compile(r"!?\[(?P<text>[^\]]*)\]\([^)]*\)")
HTML_TAG_RE = re.compile(r"<[^>]+>")
ADMONITION_RE = re.compile(r"^\s*(?:!!!|\?\?\?)\+?\s*\w+(?:\s+\"[^\"]*\")?\s*$", re.M)
ATTR_LIST_RE = re.compile(r"\{\s*[#.:][^}]*\}")
BLOCK_COMMENT_RE = re.compile(r"/\*(?P<body>.*?)\*/", re.S)
LINE_COMMENT_RE = re.compile(r"(?:^|\s)//\s?(?P<body>[^\n]*)")
TOKEN_RE = re.compile(r"[a-z][a-z0-9]+(?:[-'][a-z0-9]+)*")
STOPWORDS = frozenset("""
a about above after again against all also an and any are as at be because been before being below between both but by
can could did do does doing down during each few for from further had has have having here how if in into is it its
itself just more most no nor not now of off on once only or other our out over own same should so some such than that
the their them then there these they this those through to too under until up very was we were what when where which
while who whom why will with would you your one two each per via yet lets let get gets set sets use uses used using
""".split())


@dataclass
class Chunk:
    key: str     # the graph node it belongs to
    text: str


# --------------------------------------------------------------------------------------------
# Text


def clean_prose(prose: str) -> str:
    text = MD_LINK_RE.sub(lambda m: m.group("text"), prose)
    text = HTML_TAG_RE.sub(" ", text)
    text = ADMONITION_RE.sub(" ", text)
    text = ATTR_LIST_RE.sub(" ", text)
    text = text.replace("`", "").replace("**", "").replace("|", " ")
    return re.sub(r"[ \t]+", " ", text).strip()


def split_long(text: str, limit: int = CHUNK_CHARS) -> list[str]:
    if len(text) <= limit:
        return [text]
    pieces, current = [], ""
    for paragraph in re.split(r"\n\s*\n", text):
        if current and len(current) + len(paragraph) > limit:
            pieces.append(current)
            current = ""
        current = (current + "\n\n" + paragraph).strip()
        while len(current) > limit:
            pieces.append(current[:limit])
            current = current[limit:]
    if current:
        pieces.append(current)
    return pieces


def page_chunks(key: str, title: str, prose: str) -> list[Chunk]:
    """A page's prose, cut at its headings, each section led by the page title and its heading."""
    marks = list(HEADING_RE.finditer(prose))
    spans = [(None, 0, marks[0].start() if marks else len(prose))]
    spans += [(m.group("title"), m.end(), marks[i + 1].start() if i + 1 < len(marks) else len(prose)) for i, m in enumerate(marks)]
    chunks = []
    for heading, start, end in spans:
        body = clean_prose(prose[start:end])
        if len(body.split()) < 12:
            continue
        lead = title if not heading or heading == title else f"{title}: {clean_prose(heading)}"
        chunks += [Chunk(key, f"{lead}\n\n{piece}") for piece in split_long(body)]
    if not chunks:
        body = clean_prose(prose)
        if body:
            chunks.append(Chunk(key, f"{title}\n\n{body[:CHUNK_CHARS]}"))
    return chunks


def transcript_text(data: dict[str, Any], strings: Callable[[Any], Any]) -> str:
    """What a transcript is for: its description, its box names and the comments in its code."""
    parts = [str(data.get("description") or "")]
    names, comments = [], []
    for op in data.get("operations") or []:
        if isinstance(op, dict) and isinstance(op.get("create"), dict):
            name = op["create"].get("name")
            if isinstance(name, str):
                names.append(re.sub(r"^\s*\d+\s*[-–:.]\s*", "", name))
    for code in strings(data.get("operations")):
        comments += [m.group("body").strip(" *\n") for m in BLOCK_COMMENT_RE.finditer(code)]
        comments += [m.group("body").strip() for m in LINE_COMMENT_RE.finditer(code)]
    if names:
        parts.append("Boxes: " + "; ".join(dict.fromkeys(names)) + ".")
    parts += [re.sub(r"\s*\n\s*\*?\s*", " ", c) for c in dict.fromkeys(comments) if len(c.split()) >= 4]
    return clean_prose("\n\n".join(p for p in parts if p))


def corpus(graph: Any, repo_root: Path, *, split_fences: Callable[[str], Any], strings: Callable[[Any], Any],
           skip: set[str]) -> list[Chunk]:
    """Every page's and transcript's chunks, in graph order."""
    import yaml

    chunks: list[Chunk] = []
    for key, attrs in graph.nodes.items():
        if key in skip or attrs.get("kind") not in ("page", "transcript"):
            continue
        path = repo_root / attrs["path"]
        if attrs["kind"] == "page":
            prose = split_fences(path.read_text(encoding="utf-8", errors="replace")).prose
            chunks += page_chunks(key, str(attrs.get("label") or key), prose)
        else:
            try:
                data = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
            except yaml.YAMLError:
                continue
            text = transcript_text(data, strings)
            if text:
                chunks += [Chunk(key, piece) for piece in split_long(text)]
    return chunks


# --------------------------------------------------------------------------------------------
# Vectors


def lsa_vectors(texts: list[str], dimensions: int = LSA_DIMENSIONS) -> Any:
    """TF-IDF (sublinear term frequency, words in at least two and at most half the chunks),
    reduced to ``dimensions`` by a truncated SVD and normalised. Deterministic: the SVD starts
    from a fixed vector."""
    import numpy as np
    from scipy.sparse import csr_matrix
    from scipy.sparse.linalg import svds

    tokens = [[t for t in TOKEN_RE.findall(text.lower()) if t not in STOPWORDS and len(t) > 2] for text in texts]
    df = collections.Counter(t for doc in tokens for t in set(doc))
    n = len(texts)
    vocab = {t: i for i, t in enumerate(sorted(t for t, c in df.items() if 2 <= c <= n / 2))}
    rows, cols, vals = [], [], []
    for r, doc in enumerate(tokens):
        for t, c in collections.Counter(t for t in doc if t in vocab).items():
            rows.append(r)
            cols.append(vocab[t])
            vals.append((1 + math.log(c)) * math.log(n / df[t]))
    m = csr_matrix((vals, (rows, cols)), shape=(n, len(vocab)), dtype=np.float64)
    norms = np.sqrt(m.multiply(m).sum(axis=1)).A1
    norms[norms == 0] = 1
    m = csr_matrix(m.multiply(1 / norms[:, None]))
    k = max(2, min(dimensions, min(m.shape) - 1))
    u, s, _ = svds(m, k=k, v0=np.full(min(m.shape), 1 / math.sqrt(min(m.shape))))
    v = u * s
    return v / np.maximum(np.linalg.norm(v, axis=1, keepdims=True), 1e-12)


def model_vectors(texts: list[str], model_id: str, cache_dir: Path, *, quiet: bool = False) -> Any:
    """Sentence embeddings from a Hugging Face model, cached per text. BGE and E5 models pool on
    the first token; others (MiniLM, MPNet, ...) take the mean of their tokens."""
    import numpy as np

    cache_dir.mkdir(parents=True, exist_ok=True)
    cache_file = cache_dir / (re.sub(r"[^A-Za-z0-9._-]+", "_", model_id) + ".npz")
    digest = lambda text: hashlib.sha1(text.encode("utf-8")).hexdigest()  # noqa: E731
    cached: dict[str, Any] = {}
    if cache_file.exists():
        with np.load(cache_file) as stored:
            cached = {k: stored[k] for k in stored.files}
    wanted = [digest(t) for t in texts]
    missing = [(d, t) for d, t in dict(zip(wanted, texts)).items() if d not in cached]
    if missing:
        try:
            import torch
            from transformers import AutoModel, AutoTokenizer
        except ImportError as error:
            raise SystemExit(f"--meaning {model_id} needs torch and transformers: run with --group docs --group track ({error})")
        # CPU unless asked: on Apple's MPS a batched run handed back other sections' vectors for
        # about 1 section in 90 (copies of non-contiguous slices returning stale data), with no error.
        device = os.environ.get("AFIELD_MEANING_DEVICE", "cpu")
        tokenizer = AutoTokenizer.from_pretrained(model_id)
        model = AutoModel.from_pretrained(model_id).to(device).eval()
        first_token = any(tag in model_id.lower() for tag in ("bge", "e5-", "gte-"))
        if not quiet:
            print(f"embedding {len(missing)} new sections with {model_id} on {device}")
        with torch.no_grad():
            for start in range(0, len(missing), 32):
                batch = missing[start:start + 32]
                enc = tokenizer([t for _, t in batch], padding=True, truncation=True, max_length=512, return_tensors="pt").to(device)
                hidden = model(**enc).last_hidden_state
                if first_token:
                    pooled = hidden[:, 0]
                else:
                    mask = enc["attention_mask"].unsqueeze(-1).to(hidden.dtype)
                    pooled = (hidden * mask).sum(1) / mask.sum(1).clamp(min=1)
                pooled = torch.nn.functional.normalize(pooled.float().contiguous(), dim=-1).cpu().numpy().copy()
                for (d, _), vector in zip(batch, pooled):
                    cached[d] = vector.astype(np.float32)
        fresh = np.stack([cached[d] for d, _ in missing])
        if len(missing) > 1 and len(np.unique(fresh.round(6), axis=0)) < len(missing):
            raise SystemExit(f"{model_id} on {device} gave two different sections the same vector; "
                             "not caching them (try AFIELD_MEANING_DEVICE=cpu)")
        np.savez_compressed(cache_file, **{d: cached[d] for d in set(wanted)})
    return np.stack([cached[d] for d in wanted]).astype(np.float64)


def node_vectors(chunks: list[Chunk], backend: str, cache_dir: Path, *, quiet: bool = False) -> tuple[list[str], Any]:
    """One normalised vector per node: its chunks' vectors, weighted by the square root of their length."""
    import numpy as np

    texts = [c.text for c in chunks]
    vectors = lsa_vectors(texts) if backend == "lsa" else model_vectors(texts, backend, cache_dir, quiet=quiet)
    keys = list(dict.fromkeys(c.key for c in chunks))
    row = {k: i for i, k in enumerate(keys)}
    out = np.zeros((len(keys), vectors.shape[1]))
    for chunk, vector in zip(chunks, vectors):
        out[row[chunk.key]] += math.sqrt(len(chunk.text)) * vector
    out /= np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-12)
    # Sentence models put every text in one narrow cone (any two pages score about 0.75), so the
    # few general pages come out nearest to everything. Taking the corpus mean away spreads them.
    out -= out.mean(axis=0)
    return keys, out / np.maximum(np.linalg.norm(out, axis=1, keepdims=True), 1e-12)


# --------------------------------------------------------------------------------------------
# Graph


@dataclass
class Meaning:
    backend: str
    keys: list[str]
    similarity: Any   # keys × keys cosine
    floor: float

    def index(self) -> dict[str, int]:
        return {k: i for i, k in enumerate(self.keys)}

    def nearest(self, key: str, among: set[str] | None = None, n: int = NEIGHBOURS) -> list[tuple[float, str]]:
        i = self.index()[key]
        order = (-self.similarity[i]).argsort()
        found = []
        for j in order:
            other = self.keys[j]
            if other == key or (among is not None and other not in among):
                continue
            found.append((float(self.similarity[i, j]), other))
            if len(found) == n:
                break
        return found


def add_meaning(graph: Any, repo_root: Path, cache_dir: Path, backend: str, *, split_fences: Callable[[str], Any],
                strings: Callable[[Any], Any], skip: set[str], quiet: bool = False) -> Meaning:
    """Embed pages and transcripts, and give each a ``similar`` edge to its nearest neighbours
    that also beat the ``FLOOR_PERCENTILE`` of every pair. The edge's ``similarity`` is the cosine."""
    import numpy as np

    chunks = corpus(graph, repo_root, split_fences=split_fences, strings=strings, skip=skip)
    keys, vectors = node_vectors(chunks, backend, cache_dir, quiet=quiet)
    similarity = vectors @ vectors.T
    upper = similarity[np.triu_indices(len(keys), 1)]
    floor = float(np.percentile(upper, FLOOR_PERCENTILE)) if len(upper) else 1.0
    meaning = Meaning(backend, keys, similarity, floor)
    for key in keys:
        for score, other in meaning.nearest(key):
            if score < floor:
                break
            a, b = sorted((key, other))
            # A transcript always reads like the page it documents; that says nothing new.
            attached = {kind for pair in ((a, b), (b, a)) for kind in graph.edges.get(pair, {}).get("kinds", {})}
            if attached & {"documents", "opens"}:
                continue
            if "similar" not in graph.edges.get((a, b), {}).get("kinds", {}):   # one edge per pair, whichever end found it
                graph.edge(a, b, "similar")
                graph.edges[(a, b)]["similarity"] = round(score, 3)
        graph.nodes[key]["meaningNearest"] = round(meaning.nearest(key, n=1)[0][0], 3) if len(keys) > 1 else None
    return meaning


# --------------------------------------------------------------------------------------------
# Report


def report(meaning: Meaning, graph: Any, pg: Any, pages: list[str], *, top: int, L: Callable[[str], str],
           table: Callable[[list[str], list[list[Any]]], list[str]], code_pairs: list[tuple[float, str, str, list[str]]]) -> list[str]:
    """The ``## Meaning`` section: how far the embedding agrees with the links, and where it doesn't."""
    import networkx as nx
    import numpy as np

    nodes = graph.nodes
    index = meaning.index()
    S = meaning.similarity
    page_set = {p for p in pages if p in index}
    undirected = pg.to_undirected()
    sim = lambda a, b: float(S[index[a], index[b]])  # noqa: E731

    def apart(a: str, b: str) -> str:
        try:
            return str(nx.shortest_path_length(undirected, a, b))
        except (nx.NetworkXNoPath, nx.NodeNotFound):
            return "not connected"

    linked = [(a, b) for a, b in undirected.edges() if a in page_set and b in page_set]
    in_pages = sorted(page_set)
    rows = np.array([index[p] for p in in_pages])
    sub = S[np.ix_(rows, rows)]
    every = sub[np.triu_indices(len(in_pages), 1)]
    linked_sims = np.array([sim(a, b) for a, b in linked]) if linked else np.array([0.0])
    rank_of_link = np.array([(every < s).mean() for s in linked_sims])
    code_sims = [sim(a, b) for _, a, b, _ in code_pairs if a in index and b in index]

    out = ["## Meaning", "",
           f"Prose embedded with `{meaning.backend}` ({len(meaning.keys)} pages and transcripts; see `tools/docs_meaning.py`). "
           f"A `similar` edge joins each to its {NEIGHBOURS} nearest that also beat the {FLOOR_PERCENTILE}th percentile "
           f"of every pair (cosine ≥ {meaning.floor:.2f}); switch on **similar meaning** in the map to see them.", "",
           "**Does it see the links?** If the embedding means anything, pages that link each other should be closer "
           "than pages picked at random.", "",
           f"- every page pair: median similarity {np.median(every):.2f}",
           f"- linked page pairs ({len(linked)}): median {np.median(linked_sims):.2f}; the median linked pair is closer than "
           f"{np.median(rank_of_link):.0%} of all pairs",
           ]
    if code_sims:
        out.append(f"- pairs the code measure calls close ({len(code_sims)}): median {np.median(code_sims):.2f}, "
                   f"closer than {np.median([(every < s).mean() for s in code_sims]):.0%} of all pairs")
    out.append("")

    # ---- Close in meaning, no link
    pairs = []
    for i, a in enumerate(in_pages):
        for j in range(i + 1, len(in_pages)):
            s = float(sub[i, j])
            if s >= meaning.floor:
                b = in_pages[j]
                if not pg.has_edge(a, b) and not pg.has_edge(b, a):
                    pairs.append((s, a, b))
    pairs.sort(reverse=True)
    code_close = {frozenset((a, b)) for _, a, b, _ in code_pairs}
    out += [f"**Close in meaning, no link**: page pairs at or above the floor with no link either way ({len(pairs)}). "
            "\"Code\" marks a pair the shared-code measure finds too.", ""]
    out += table(["page", "page", "similarity", "links apart", "sections", "code"],
                 [[L(a), L(b), f"{s:.2f}", apart(a, b),
                   nodes[a]["system"] if nodes[a]["system"] == nodes[b]["system"] else f"{nodes[a]['system']} / {nodes[b]['system']}",
                   "yes" if frozenset((a, b)) in code_close else ""] for s, a, b in pairs[:top]])
    out.append("")

    # ---- Reads like another section
    filed_away = []
    for p in in_pages:
        near = meaning.nearest(p, among=page_set, n=SECTION_NEIGHBOURS)
        counts = collections.Counter(nodes[o]["system"] for _, o in near)
        own = nodes[p]["system"]
        if not counts or own in ("(unlisted)",):
            continue
        section, n = counts.most_common(1)[0]
        if section != own and counts.get(own, 0) <= 1 and n >= SECTION_NEIGHBOURS // 2:
            filed_away.append((n, p, section, counts.get(own, 0), near))
    filed_away.sort(key=lambda r: (-r[0], -r[4][0][0]))
    out += [f"**Reads like another section**: of the page's {SECTION_NEIGHBOURS} nearest pages in meaning, at least half are "
            f"from one other section and at most one from its own ({len(filed_away)}).", ""]
    out += table(["page", "filed under", "reads like", "nearest of its own", "nearest pages"],
                 [[L(p), nodes[p]["system"], f"{section} ({n}/{SECTION_NEIGHBOURS})", f"{own_n}/{SECTION_NEIGHBOURS}",
                   ", ".join(L(o) for _, o in near[:3])] for n, p, section, own_n, near in filed_away[:top]])
    out.append("")

    # ---- Transcripts that read like another page
    strays = []
    for t in (k for k in meaning.keys if nodes[k]["kind"] == "transcript"):
        documented = [b for (a, b), e in graph.edges.items() if a == t and "documents" in e["kinds"] and b in page_set]
        if not documented:
            continue
        near = meaning.nearest(t, among=page_set, n=3)
        if not any(o in documented for _, o in near):
            best = max(documented, key=lambda d: sim(t, d))
            strays.append((near[0][0] - sim(t, best), t, best, near))
    strays.sort(reverse=True)
    documented_count = sum(1 for k in meaning.keys if nodes[k]["kind"] == "transcript"
                           and any(a == k and "documents" in e["kinds"] for (a, _), e in graph.edges.items()))
    out += [f"**Transcripts that read like another page**: the page a transcript documents is not among the three "
            f"pages nearest its description and comments ({len(strays)} of {documented_count}). Either the "
            "transcript is filed on the wrong page, or its description doesn't say what it does.", ""]
    out += table(["transcript", "documents", "similarity", "nearest page", "similarity"],
                 [[L(t), L(d), f"{sim(t, d):.2f}", L(near[0][1]), f"{near[0][0]:.2f}"] for _, t, d, near in strays[:top]])
    out.append("")
    return out

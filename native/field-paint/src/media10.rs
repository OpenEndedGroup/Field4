//! What the newer engines bring, behind the C ABI: how a canvas behaves (`field_paint_canvas_options`),
//! paint loaded as measured pigments instead of as a colour, and the dry media: pastel sticks,
//! smudging, fixing, dusting, blowing, tapping, and a sheet laid over the picture as a mask.

use crate::tools::{bead, dip, engine_of, hand_bytes, number, within};
use crate::{guard, Studio};
use paint::field::bristles::Bristles;
use paint::field::shares;
use paint::pastel::{AreaRub, Pattern, Pose, Section, Stick, StrokePoint};
use paint::{Canvas, Held, Knife, Mask, Paint, Palette, Style};
use std::cell::RefCell;
use std::ffi::{c_char, CStr, CString};

// the features of a canvas, as bits (Kotlin's `PaintFeatures`)
const DRAIN: i32 = 1;
const GLAZE_FILM: i32 = 2;
const KNIFE_SKIM: i32 = 4;
const BLEND_FEATHER: i32 = 8;
const BRUSH_SKIM: i32 = 16;
const RAG_LIFT: i32 = 32;
const LIQUID_FILM_LEVELS: i32 = 64;
const SEALED_DRAWING_GUIDE: i32 = 128;
const DRAWING_OPTICS: i32 = 256;
/// Paint remembers the tubes it was mixed from. A property of the paint, not of the canvas.
const CARRIED_PAINT: i32 = 512;
const SKIN: i32 = 1024;
const ALL: i32 = 2047;

/// Choose how a new canvas behaves (`bits`, above), before anything is painted on it: whether
/// drawing is seen as a layer of particles cannot change once there is a drawing.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_canvas_options(c: *mut Studio, bits: i32) -> i32 {
    guard(-1, || {
        if bits & !ALL != 0 {
            return Err(format!("unknown paint features {bits:#x}"));
        }
        let st = unsafe { &mut *c };
        let e = st.canvas.engine();
        if bits & SKIN != 0 && e < paint::PIGMENT_MIXER {
            return Err(format!("a drying skin needs engine 9 or 10, not {e}"));
        }
        let on = |b: i32| bits & b != 0;
        let blank = Canvas::new(1, 1.0, [0.0; 3]);
        let was = std::mem::replace(&mut st.canvas, blank);
        st.canvas = was
            .with_drain(on(DRAIN))
            .with_glaze_film(on(GLAZE_FILM))
            .with_knife_skim(on(KNIFE_SKIM))
            .with_blend_feather(on(BLEND_FEATHER))
            .with_brush_skim(on(BRUSH_SKIM))
            .with_rag_lift(on(RAG_LIFT))
            .with_liquid_film_levels(on(LIQUID_FILM_LEVELS))
            .with_sealed_drawing_guide(on(SEALED_DRAWING_GUIDE))
            .with_drawing_optics(on(DRAWING_OPTICS))
            .with_material(on(SKIN) as u32);
        st.carried = on(CARRIED_PAINT);
        Ok(0)
    })
}

/// The canvas's features, as `field_paint_canvas_options` takes them.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_canvas_features(c: *const Studio) -> i32 {
    guard(-1, || {
        let st = unsafe { &*c };
        Ok(features(st))
    })
}

fn features(st: &Studio) -> i32 {
    let c = &st.canvas;
    let mut bits = 0;
    for (on, b) in [
        (c.drain(), DRAIN), (c.glaze_film(), GLAZE_FILM), (c.knife_skim(), KNIFE_SKIM), (c.blend_feather(), BLEND_FEATHER),
        (c.brush_skim(), BRUSH_SKIM), (c.rag_lift(), RAG_LIFT), (c.liquid_film_levels(), LIQUID_FILM_LEVELS),
        (c.sealed_drawing_guide(), SEALED_DRAWING_GUIDE), (c.drawing_optics(), DRAWING_OPTICS), (st.carried, CARRIED_PAINT), (c.material() > 0, SKIN),
    ] {
        if on {
            bits |= b;
        }
    }
    bits
}

/// What a canvas file of this library starts with, before `Studio::write_state`'s bytes: this, a byte
/// of flags for what the crate doesn't keep (`FILE_CARRIED`: its paint carries its tubes, which the
/// crate leaves to whoever mixes it; `FILE_TOOTH`: the pores of a watercolour paper follow, a count
/// and that many f32), and those. It is also how Kotlin tells whose file it is.
pub(crate) const FILE: &[u8; 8] = b"FPENGN10";

const FILE_CARRIED: u8 = 1;
const FILE_TOOTH: u8 = 2;

pub(crate) fn write_file(st: &Studio, out: &mut impl std::io::Write) -> std::io::Result<()> {
    let tooth = st.canvas.tooth();
    out.write_all(FILE)?;
    out.write_all(&[if st.carried { FILE_CARRIED } else { 0 } | if tooth.is_some() { FILE_TOOTH } else { 0 }])?;
    if let Some(t) = tooth {
        out.write_all(&(t.len() as u64).to_le_bytes())?;
        for v in t {
            out.write_all(&v.to_le_bytes())?;
        }
    }
    st.write_state(out)
}

pub(crate) fn read_file(input: &mut impl std::io::Read) -> Result<Studio, String> {
    let mut head = [0u8; 9];
    input.read_exact(&mut head).map_err(|e| e.to_string())?;
    if &head[..8] != FILE || head[8] & !(FILE_CARRIED | FILE_TOOTH) != 0 {
        return Err("not a canvas of paint engines 7 to 10".into());
    }
    let mut tooth = None;
    if head[8] & FILE_TOOTH != 0 {
        let mut n = [0u8; 8];
        input.read_exact(&mut n).map_err(|e| e.to_string())?;
        let bytes = u64::from_le_bytes(n).checked_mul(4).ok_or("not a canvas of paint engines 7 to 10")?;
        let mut b = Vec::new(); // (grown as it is read, so a damaged count can't ask for the machine's memory)
        std::io::Read::read_to_end(&mut std::io::Read::take(&mut *input, bytes), &mut b).map_err(|e| e.to_string())?;
        tooth = Some(b.chunks_exact(4).map(|v| f32::from_le_bytes([v[0], v[1], v[2], v[3]])).collect::<Vec<_>>());
    }
    let mut st = Studio::read_state(input)?;
    engine_of(st.canvas.engine() as i32)?;
    st.carried = head[8] & FILE_CARRIED != 0;
    if let Some(t) = tooth {
        st.canvas.set_tooth(t)?;
    }
    Ok(st)
}

/// How much of a watercolour paper is air, which is how much pastel its pores hold.
pub(crate) fn porosity(paper: &str) -> f32 {
    match paper {
        "hot press" => 0.5,
        "cold press" => 0.58,
        "rough" => 0.65,
        _ => 0.6,
    }
}

// ---- pigments ----------------------------------------------------------------------------------

thread_local! {
    /// Every catalogue tube, as the last engine and features asked for it (building it reads the
    /// measured spectra). A pigment's index is its place in the catalogue, whichever they are.
    static PALETTE: RefCell<Option<(u32, i32, Palette)>> = const { RefCell::new(None) };
}

fn with_palette<T>(engine: i32, bits: i32, f: impl FnOnce(&Palette) -> Result<T, String>) -> Result<T, String> {
    let e = engine_of(engine)?;
    let bits = bits & (DRAIN | GLAZE_FILM | CARRIED_PAINT);
    PALETTE.with(|p| {
        let mut p = p.borrow_mut();
        let (pe, pb, pal) = p.get_or_insert_with(|| (0, 0, Palette::new("field", paint::palette::catalog())));
        if (*pe, *pb) != (e, bits) {
            (*pe, *pb) = (e, bits);
            pal.engine = e;
            pal.drain = bits & DRAIN != 0;
            pal.glaze_film = bits & GLAZE_FILM != 0;
            pal.carried_paint = bits & CARRIED_PAINT != 0;
        }
        f(pal)
    })
}

/// `names` (separated by newlines) and `parts` as shares of the palette's tubes.
fn tubes(pal: &Palette, names: *const c_char, parts: *const f32, n: i32) -> Result<Vec<(usize, f32)>, String> {
    let names = unsafe { CStr::from_ptr(names) }.to_str().map_err(|e| e.to_string())?;
    let names: Vec<&str> = names.split('\n').collect();
    if n < 1 || names.len() != n as usize {
        return Err(format!("{} tube names for {n} parts", names.len()));
    }
    let parts = unsafe { std::slice::from_raw_parts(parts, n as usize) };
    let mut ps: Vec<(usize, f32)> = Vec::new();
    for (nm, &f) in names.iter().zip(parts) {
        let i = pal.tubes.iter().position(|t| t.name == *nm).ok_or_else(|| format!("no tube named {nm:?}"))?;
        let f = number(f, "a tube's part")?.max(0.0);
        match ps.iter_mut().find(|p| p.0 == i) {
            Some(p) => p.1 += f,
            None => ps.push((i, f)),
        }
    }
    let sum: f32 = ps.iter().map(|p| p.1).sum();
    if !(sum.is_finite() && sum > 0.0) {
        return Err("tube parts sum to zero".into());
    }
    ps.iter_mut().for_each(|p| p.1 /= sum);
    Ok(ps)
}

fn medium_of(medium: f32) -> Result<f32, String> {
    within(medium, -0.5..=1.0, "medium (-0.5 drained of oil, 1 a glaze)")
}

/// The pile those tubes make, let down with `medium`, thinned as `paint_of` thins.
#[allow(clippy::too_many_arguments)]
fn tube_paint(names: *const c_char, parts: *const f32, n: i32, engine: i32, bits: i32, medium: f32, thinner: f32, turps: f32, oil: f32) -> Result<Paint, String> {
    with_palette(engine, bits, |pal| {
        let mut p = pal.pile(tubes(pal, names, parts, n)?).laid(medium_of(medium)?);
        if turps.is_finite() {
            p.solvent = turps;
        }
        if oil.is_finite() {
            p.oil *= oil;
        }
        Ok(p.with_thinner(if thinner.is_finite() { thinner } else { 0.0 }))
    })
}

/// `field_paint_mix_tubes` with the engine whose pigments mix and the features that change them:
/// what the pile looks like, for anything that needs a colour. `medium` may be negative, down to
/// -0.5: paint drained of its oil.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_mix_tubes_v2(names: *const c_char, parts: *const f32, n: i32, engine: i32, bits: i32, medium: f32, out: *mut f32) -> i32 {
    guard(-1, || {
        let p = tube_paint(names, parts, n, engine, bits, medium, f32::NAN, f32::NAN, f32::NAN)?;
        unsafe { std::slice::from_raw_parts_mut(out, 6) }.copy_from_slice(&[p.color[0], p.color[1], p.color[2], p.scatter, p.stiff, p.drying]);
        Ok(0)
    })
}

/// The colour the tubes' pigments have dry, as pastel or powder: paler than in oil, linear, into
/// `out[0..3]`.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_dry_color(names: *const c_char, parts: *const f32, n: i32, engine: i32, out: *mut f32) -> i32 {
    guard(-1, || {
        let c = with_palette(engine, 0, |pal| Ok(pal.dry_color(&tubes(pal, names, parts, n)?)))?;
        unsafe { std::slice::from_raw_parts_mut(out, 3) }.copy_from_slice(&c);
        Ok(0)
    })
}

/// `field_paint_brush_load_v2` with the paint given as its tubes: it stays those pigments on the
/// brush and on the canvas, instead of the pigments that would match its colour.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_brush_load_tubes(
    h: *mut Held, names: *const c_char, parts: *const f32, n: i32, engine: i32, bits: i32, medium: f32,
    amount: f32, wipe: f32, thinner: f32, turps: f32, oil: f32, side: f32, share: f32, streak: f32, part_seed: u64,
) -> i32 {
    guard(-1, || {
        let p = tube_paint(names, parts, n, engine, bits, medium, thinner, turps, oil)?;
        dip(unsafe { &mut *h }, p, amount, wipe, side, share, streak, part_seed)
    })
}

/// `field_paint_dbrush_load` with the paint given as its tubes.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_dbrush_load_tubes(
    b: *mut Bristles, names: *const c_char, parts: *const f32, n: i32, engine: i32, bits: i32, medium: f32,
    amount: f32, wipe: f32, thinner: f32, turps: f32, oil: f32, side: f32, share: f32, streak: f32, part_seed: u64,
) -> i32 {
    guard(-1, || {
        let p = tube_paint(names, parts, n, engine, bits, medium, thinner, turps, oil)?;
        let b = unsafe { &mut *b };
        b.belly = None;
        dip(b.held.as_mut().ok_or("this brush has no bristles for oil")?, p, amount, wipe, side, share, streak, part_seed)
    })
}

/// `field_paint_knife_load` with the paint given as its tubes.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_knife_load_tubes(
    k: *mut Knife, names: *const c_char, parts: *const f32, n: i32, engine: i32, bits: i32, medium: f32,
    amount: f32, wipe: i32, thinner: f32, turps: f32, oil: f32,
) -> i32 {
    guard(-1, || {
        let p = tube_paint(names, parts, n, engine, bits, medium, thinner, turps, oil)?;
        bead(unsafe { &mut *k }, p, amount, wipe != 0)
    })
}

/// `field_paint_work` with the paint given as its tubes, each stroke's mixture straying a little
/// from the pile as upstream's palettes let it.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_work_tubes(
    c: *mut Studio, xy: *const f32, ring_sizes: *const i32, rings: i32, feather: f32,
    preset: i32, angle: f32, angle_jitter: f32, names: *const c_char, parts: *const f32, n: i32, bits: i32, medium: f32,
    len0: f32, len1: f32, coverage: f32, p0: f32, p1: f32, cross: f32,
    order: i32, sweep: f32, clip: i32, width: f32, seed: u64,
) -> i32 {
    guard(-1, || {
        let medium = medium_of(medium)?;
        let engine = unsafe { &*c }.canvas.engine() as i32;
        with_palette(engine, bits, |pal| {
            let pile = pal.pile(tubes(pal, names, parts, n)?);
            let style = Style::oil();
            crate::work(c, &style, xy, ring_sizes, rings, feather, preset, angle, angle_jitter, len0, len1, coverage, p0, p1, cross, order, sweep, clip, width, seed,
                |hd| hd.piled(pal, pile, medium))
        })
    })
}

/// A knife whose paint mixes as `engine` mixes.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_knife_new_v2(width: f32, engine: i32) -> *mut Knife {
    guard(std::ptr::null_mut(), || {
        if !(width.is_finite() && (1.0..=1000.0).contains(&width)) {
            return Err(format!("a knife's blade is 1 to 1000 units long, not {width}"));
        }
        Ok(Box::into_raw(Box::new(Knife::new(width).with_engine(engine_of(engine)?))))
    })
}

/// `name\tshare` a line, largest share first; empty where the paint does not say. Free it with
/// `field_paint_free_string`.
fn named(parts: &[(usize, f32)]) -> Result<*mut c_char, String> {
    let s = with_palette(0, 0, |pal| {
        Ok(shares(parts).iter().filter(|p| p.0 < pal.tubes.len()).map(|p| format!("{}\t{}\n", pal.tubes[p.0].name, p.1)).collect::<String>())
    })?;
    Ok(CString::new(s).map_err(|e| e.to_string())?.into_raw())
}

/// The tubes in the paint a brush carries (`named`).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_brush_tubes(h: *const Held) -> *mut c_char {
    guard(std::ptr::null_mut(), || named(&unsafe { &*h }.carried_parts()))
}

/// The tubes in the paint on a knife (`named`).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_knife_tubes(k: *const Knife) -> *mut c_char {
    guard(std::ptr::null_mut(), || named(unsafe { &*k }.carried_parts()))
}

/// The tubes in the wet paint at (`x`, `y`) (`named`).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_tubes_at(c: *const Studio, x: f32, y: f32) -> *mut c_char {
    guard(std::ptr::null_mut(), || named(&unsafe { &*c }.canvas.wet_parts_at(number(x, "x")?, number(y, "y")?)))
}

// ---- pastel ------------------------------------------------------------------------------------

/// A pastel: `kind` 0 a round stick, 1 a square one, 2 a pencil; `soft` 0 hard .. 1 soft; `size` its
/// diameter or side, mm; `length` mm (NaN: as made).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_stick_new(kind: i32, r: f32, g: f32, b: f32, soft: f32, size: f32, length: f32) -> *mut Stick {
    guard(std::ptr::null_mut(), || {
        let rgb = [number(r, "red")?, number(g, "green")?, number(b, "blue")?].map(|v| v.clamp(0.0, 1.0));
        let soft = within(soft, 0.0..=1.0, "softness")?;
        let size = within(size, 0.5..=60.0, "a stick's thickness, mm")?;
        let mut s = match kind {
            0 => Stick::round(rgb, soft, size),
            1 => Stick::square(rgb, soft, size),
            2 => Stick::pencil(rgb, soft, size),
            k => return Err(format!("unknown pastel kind {k}")),
        };
        if length.is_finite() {
            s.length_mm = within(length, 2.0..=400.0, "a stick's length, mm")?;
        }
        Ok(Box::into_raw(Box::new(s)))
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn field_paint_stick_free(s: *mut Stick) {
    if !s.is_null() {
        unsafe { drop(Box::from_raw(s)) }
    }
}

/// `[r, g, b, length mm, thickness mm, worn faces]`.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_stick_info(s: *const Stick, out: *mut f32) -> i32 {
    guard(-1, || {
        let s = unsafe { &*s };
        let size = match s.section {
            Section::Round { d_mm } => d_mm,
            Section::Square { side_mm } => side_mm,
        };
        unsafe { std::slice::from_raw_parts_mut(out, 6) }.copy_from_slice(&[s.color[0], s.color[1], s.color[2], s.length_mm, size, s.facets.len() as f32]);
        Ok(0)
    })
}

const STICK: &[u8; 4] = b"FPS1";

fn write_stick(s: &Stick) -> Vec<u8> {
    let mut b = STICK.to_vec();
    let (kind, size) = match s.section {
        Section::Round { d_mm } => (0u8, d_mm),
        Section::Square { side_mm } => (1, side_mm),
    };
    b.push(kind);
    for v in [size, s.length_mm, s.hardness, s.wear, s.color[0], s.color[1], s.color[2]] {
        b.extend(v.to_le_bytes());
    }
    b.extend((s.facets.len() as u32).to_le_bytes());
    s.facets.iter().flatten().for_each(|v| b.extend(v.to_le_bytes()));
    b
}

fn read_stick(b: &[u8]) -> Result<Stick, String> {
    const HEAD: usize = 4 + 1 + 7 * 4 + 4;
    if b.len() < HEAD || &b[..4] != STICK {
        return Err("not a saved pastel".into());
    }
    let n = u32::from_le_bytes(b[HEAD - 4..HEAD].try_into().unwrap()) as usize;
    if !(1..=4096).contains(&n) || b.len() != HEAD + n * 16 {
        return Err("a saved pastel cut short".into());
    }
    let f = |at: usize| f32::from_le_bytes(b[at..at + 4].try_into().unwrap());
    let v: [f32; 7] = std::array::from_fn(|i| f(5 + 4 * i));
    let facets: Vec<[f32; 4]> = (0..n).map(|i| std::array::from_fn(|k| f(HEAD + 16 * i + 4 * k))).collect();
    if v.iter().chain(facets.iter().flatten()).any(|x| !x.is_finite()) || v[0] <= 0.0 || v[1] <= 0.0 || v[2] <= 0.0 || v[3] < 0.0 {
        return Err("a saved pastel that is not one".into());
    }
    let section = match b[4] {
        0 => Section::Round { d_mm: v[0] },
        1 => Section::Square { side_mm: v[0] },
        k => return Err(format!("a saved pastel of an unknown shape {k}")),
    };
    Ok(Stick { section, length_mm: v[1], facets, hardness: v[2], wear: v[3], color: [v[4], v[5], v[6]] })
}

#[unsafe(no_mangle)]
pub extern "C" fn field_paint_stick_state(s: *const Stick, out: *mut *mut u8, out_len: *mut i64) -> i32 {
    guard(-1, || {
        hand_bytes(write_stick(unsafe { &*s }), out, out_len);
        Ok(0)
    })
}

#[unsafe(no_mangle)]
pub extern "C" fn field_paint_stick_from_state(bytes: *const u8, len: i64) -> *mut Stick {
    guard(std::ptr::null_mut(), || {
        Ok(Box::into_raw(Box::new(read_stick(unsafe { std::slice::from_raw_parts(bytes, len.max(0) as usize) })?)))
    })
}

/// Refuse a path that would take minutes: too many points, or too long for the canvas's pixels.
fn check_path(c: &Canvas, pts: &[(f32, f32)]) -> Result<(), String> {
    if pts.len() > 4096 {
        return Err(format!("a path of {} points: at most 4096", pts.len()));
    }
    let samples = paint::path::length(pts) * c.frame().scale;
    if !(samples.is_finite() && samples <= 100_000.0 && samples * pts.len() as f32 <= 1e7) {
        return Err("a path too long to draw in one go: draw it in pieces".into());
    }
    Ok(())
}

fn spend(c: &mut Studio, secs: f32) {
    c.canvas.tally_mut().secs += secs as f64;
}

/// Move the hand so that what the stick rubs on, not the middle of its end, follows the path.
fn put_mark_on_path(s: &Stick, pts: &mut [StrokePoint], mm_per_unit: f32) {
    let force = (pts.iter().map(|p| p.pose.force).sum::<f32>() / pts.len() as f32).max(0.05);
    let mut known: Vec<((i32, i32), (f32, f32))> = Vec::new(); // by altitude and roll, to a degree
    for p in pts {
        let key = (p.pose.alt.to_degrees().round() as i32, p.pose.roll.to_degrees().rem_euclid(360.0).round() as i32);
        let (x, y) = known.iter().find(|k| k.0 == key).map(|k| k.1).unwrap_or_else(|| {
            let at = Canvas::stick_rests(s, force, (key.0 as f32).to_radians(), (key.1 as f32).to_radians());
            known.push((key, at));
            at
        });
        let (sin, cos) = p.pose.az.sin_cos();
        p.x -= (x * cos - y * sin) / mm_per_unit;
        p.y -= (x * sin + y * cos) / mm_per_unit;
    }
}

/// Draw the stick through `n` points of 7 floats: x, y (canvas units), force (N), altitude (radians
/// above the paper: 0 on its side), azimuth, roll (radians), speed (mm/s). `out` gets `[pastel laid
/// mm³, seconds, share lost on wet paint mm³]`.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_stick_stroke(c: *mut Studio, s: *mut Stick, v: *const f32, n: i32, out: *mut f32) -> i32 {
    guard(-1, || {
        if n < 2 {
            return Err(format!("a pastel stroke needs two points, got {n}"));
        }
        let v = unsafe { std::slice::from_raw_parts(v, 7 * n as usize) };
        let mut pts = Vec::with_capacity(n as usize);
        for p in v.chunks_exact(7) {
            pts.push(StrokePoint {
                x: number(p[0], "x")?, y: number(p[1], "y")?,
                pose: Pose {
                    force: within(p[2], 0.0..=20.0, "a stick's force, newtons")?,
                    alt: within(p[3], 0.0..=std::f32::consts::FRAC_PI_2 + 1e-4, "a stick's altitude, radians")?,
                    az: number(p[4], "azimuth")?, roll: number(p[5], "roll")?,
                },
                speed: within(p[6], 0.0..=5000.0, "a stick's speed, mm/s")?,
            });
        }
        let c = unsafe { &mut *c };
        check_path(&c.canvas, &pts.iter().map(|p| (p.x, p.y)).collect::<Vec<_>>())?;
        let s = unsafe { &mut *s };
        put_mark_on_path(s, &mut pts, c.mm_per_unit());
        let laid = c.oil(|c| c.stick_stroke(s, &pts));
        spend(c, laid.secs + 0.25);
        unsafe { std::slice::from_raw_parts_mut(out, 3) }.copy_from_slice(&[laid.volume_mm3, laid.secs, laid.on_wet]);
        Ok(0)
    })
}

fn some(v: f32) -> Option<f32> {
    v.is_finite().then_some(v)
}

/// Rub the pastel along a path with a finger, or a stump whose contact is `pad` mm² (NaN: a finger).
/// `force` N, `speed` mm/s (NaN: usual).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_smudge(c: *mut Studio, xy: *const f32, n: i32, force: f32, pad: f32, speed: f32) -> i32 {
    guard(-1, || {
        let pts = crate::points(xy, n)?;
        let c = unsafe { &mut *c };
        check_path(&c.canvas, &pts)?;
        let force = within(some(force).unwrap_or(paint::pastel::SMUDGE_PATH_FORCE), paint::pastel::SMUDGE_MIN_FORCE..=10.0, "a finger's force, newtons")?;
        let speed = within(some(speed).unwrap_or(paint::pastel::SMUDGE_PATH_SPEED), 1.0..=5000.0, "a finger's speed, mm/s")?;
        let pad = some(pad).map(|p| within(p, 0.5..=400.0, "the pad's contact, mm²")).transpose()?;
        let secs = c.oil(|c| c.rub(&pts, force, pad, speed));
        spend(c, secs + 0.5);
        Ok(0)
    })
}

/// Rub a whole region (rings as `field_paint_work`), in circles (`pattern` 0), strokes (1), or as the
/// pad would be used (-1); any other NaN or `passes` 0 is upstream's usual. Returns the strokes made.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_smudge_area(
    c: *mut Studio, xy: *const f32, ring_sizes: *const i32, rings: i32, feather: f32,
    force: f32, pad: f32, speed: f32, angle: f32, passes: i32, pattern: i32,
) -> i32 {
    guard(-1, || {
        let c = unsafe { &mut *c };
        let m = crate::region(&c.canvas, xy, ring_sizes, rings, feather)?;
        let o = AreaRub {
            force: some(force), pad_mm2: some(pad), speed: some(speed), angle_deg: some(angle).map(f32::to_degrees),
            passes: (passes > 0).then_some(passes as u32),
            pattern: match pattern {
                0 => Some(Pattern::Circles),
                1 => Some(Pattern::Strokes),
                _ => None,
            },
        };
        let r = c.oil(|c| c.rub_area(&m, o))?;
        spend(c, r.secs);
        Ok(r.strokes as i32)
    })
}

/// How much resin a spray of fixative leaves on pastel, which darkens it a little.
const FIXATIVE: f32 = 0.15;

/// Fix the drawing: graphite and chalk, and pastel too, in upstream's order.
pub(crate) fn fix(c: &mut Canvas, m: Option<&Mask>) {
    let optics = c.drawing_optics();
    if !optics {
        c.fix_drawing(m);
    }
    c.fix_pastel(m, FIXATIVE);
    if optics {
        c.fix_drawing(m);
    }
}

/// `field_paint_fix_drawing` inside a region only.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_fix_region(c: *mut Studio, xy: *const f32, ring_sizes: *const i32, rings: i32, feather: f32) -> i32 {
    guard(-1, || {
        let c = unsafe { &mut *c };
        let m = crate::region(&c.canvas, xy, ring_sizes, rings, feather)?;
        fix(&mut c.canvas, Some(&m));
        Ok(0)
    })
}

/// Sweep loose pastel off with a dry, clean brush pressed at `p`, its hair filling with dust. Returns
/// mm³ taken off the paper.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_dust(c: *mut Studio, h: *mut Held, xy: *const f32, n: i32, p: f32) -> f64 {
    guard(f64::NAN, || {
        let pts = crate::points(xy, n)?;
        let (c, h) = (unsafe { &mut *c }, unsafe { &mut *h });
        check_path(&c.canvas, &pts)?;
        if h.fullness() > 0.02 {
            return Err("dusting pastel needs a clean, dry brush: this one has paint in it, so wipe it first".into());
        }
        let p = within(p, 0.0..=1.0, "pressure")?;
        let w_mm = h.tool.width * c.canvas.mm_per_unit();
        let holds = paint::sheet::BRUSH_HOLDS_MG_MM3 * w_mm * 2.0 * 0.3 * w_mm;
        let (taken, secs) = c.canvas.dust_pastel(h.tool.mark_width(p), paint::sheet::HOG_TIP_UM, &pts, &mut h.pastel_mg, holds);
        spend(c, secs);
        Ok(taken as f64)
    })
}

/// Blow at (`x`, `y`) from `distance` mm, the air `speed` m/s from an opening `nozzle` mm across:
/// loose pastel lifts and comes down around it. Returns mm³ that left the paper.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_blow_dust(c: *mut Studio, x: f32, y: f32, distance: f32, speed: f32, nozzle: f32) -> f64 {
    guard(f64::NAN, || {
        let c = unsafe { &mut *c };
        let gone = c.canvas.blow_pastel(
            number(x, "x")?, number(y, "y")?, within(distance, 5.0..=500.0, "the distance blown from, mm")?,
            within(speed, 1.0..=80.0, "the air's speed, m/s")?, within(nozzle, 1.0..=40.0, "the opening, mm")?,
        );
        spend(c, 1.5);
        Ok(gone as f64)
    })
}

/// Stand the board up and tap it, `g` times gravity: the heaps of loose pastel fall away. Returns mm³
/// lost.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_tap(c: *mut Studio, g: f32) -> f64 {
    guard(f64::NAN, || {
        let c = unsafe { &mut *c };
        let gone = c.canvas.tap_pastel(within(g, 0.1..=1000.0, "a tap, in g")?);
        spend(c, 3.0);
        Ok(gone as f64)
    })
}

/// Lay a sheet of `grammage` g/m² over a region: what is drawn lands on it instead, until it is
/// lifted (`field_paint_lift_mask`).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_lay_mask(c: *mut Studio, xy: *const f32, ring_sizes: *const i32, rings: i32, feather: f32, grammage: f32, r: f32, g: f32, b: f32) -> i32 {
    guard(-1, || {
        let c = unsafe { &mut *c };
        let m = crate::region(&c.canvas, xy, ring_sizes, rings, feather)?;
        let sheet = paint::paper::Paper { grammage: within(grammage, 10.0..=1000.0, "a sheet's weight, g/m²")?, ..paint::paper::Paper::drawing(0) };
        let micro = c.canvas.mean_micro_um().unwrap_or(8.0);
        c.canvas.lay_sheet(&m, sheet.caliper_um(), micro, [number(r, "red")?, number(g, "green")?, number(b, "blue")?])?;
        spend(c, 4.0);
        Ok(0)
    })
}

/// Lift the sheet and what was drawn on it. Returns 1, or 0 when none was lying there.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_lift_mask(c: *mut Studio) -> i32 {
    guard(-1, || {
        let c = unsafe { &mut *c };
        let lifted = c.canvas.lift_sheet();
        if lifted {
            spend(c, 2.0);
        }
        Ok(lifted as i32)
    })
}

/// Whether the canvas is paper (bit 0) and has a sheet over it (bit 1).
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_sheet(c: *const Studio) -> i32 {
    guard(-1, || {
        let c = &unsafe { &*c }.canvas;
        Ok(c.is_paper() as i32 | (c.has_sheet() as i32) << 1)
    })
}

/// What a fingertip finds at (`x`, `y`), in words. Free it with `field_paint_free_string`.
#[unsafe(no_mangle)]
pub extern "C" fn field_paint_feel(c: *const Studio, x: f32, y: f32) -> *mut c_char {
    guard(std::ptr::null_mut(), || {
        let s = unsafe { &*c }.canvas.feel(number(x, "x")?, number(y, "y")?);
        Ok(CString::new(s).map_err(|e| e.to_string())?.into_raw())
    })
}

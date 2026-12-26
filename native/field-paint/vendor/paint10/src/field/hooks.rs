//! What Field changes inside upstream's two paint exchanges (`bristle::exchange` and
//! `engine7::exchange::contact`), written once so that they cannot drift apart. Each is exactly
//! upstream's arithmetic at a dial's ordinary values: `tooth` 0, stiffness up to 1, `travel` 1, no
//! noise identity and no warp.

use crate::bristle::{Surf, Tool};
use crate::rng::hash2;
use crate::smoothstep;

/// The contact threshold a bristle run dry is drawn up to by `Tool::tooth`: a little above the
/// ground's local median height (0.5 in `Canvas::surf`'s base).
pub(crate) const DRY_TH: f32 = 0.55;

/// How far down the tooth a bristle reaches, by pressure (`reach`) and by its paint (`wick`).
/// `tool.tooth` draws the reach by pressure up toward `DRY_TH` as the bristle dries (`wet` 1 to 0):
/// on a ground with grain only the peaks clear it, on a smooth one the bristle still touches.
#[inline(always)]
pub(crate) fn threshold(tool: &Tool, reach: f32, wick: f32, liquid: f32, full: f32) -> f32 {
    if tool.tooth == 0.0 { return 1.0 - reach.max(wick) * 1.6; }
    let by_press = 1.0 - reach * 1.6;
    let by_press = if by_press < DRY_TH || tool.tooth < 0.0 { by_press + (DRY_TH - by_press) * tool.tooth * dryness(liquid, full) } else { by_press };
    by_press.min(1.0 - wick * 1.6)
}

#[inline(always)]
fn dryness(liquid: f32, full: f32) -> f32 { 1.0 - smoothstep(0.1, 0.8, liquid / full) }

/// The plough of a bristle run dry on the tooth: it skates, pushing less.
#[inline(always)]
pub(crate) fn dry_push(tool: &Tool, push_k: f32, liquid: f32, full: f32) -> f32 {
    if tool.tooth == 0.0 { push_k } else { push_k * (1.0 - tool.tooth * dryness(liquid, full)).max(0.0) }
}

/// How far paint is stiff enough to hold hairs together, with no upper limit: paint stiffer than
/// tube paint holds them in fewer, wider clumps.
#[inline(always)]
pub(crate) fn stiffen(stiff: f32, solvent: f32) -> f32 { (((stiff * (1.0 - solvent).powi(2)).max(0.0) - 0.4) / 0.6).max(0.0) }

/// A clumped hair's deposit: `band` (0..1) is where it lies between ridge and furrow. Past tube
/// paint's stiffness the ridges' contrast rises toward full rather than past it, which would lay
/// nothing, and the paste is harder to push off the hair.
#[inline(always)]
pub(crate) fn ridge(dep_total: f32, stiffen: f32, band: f32) -> f32 {
    if stiffen <= 1.0 { return dep_total * (1.0 + 0.6 * stiffen * (2.0 * band - 1.0)); }
    let contrast = 1.0 - 0.4 * (-1.5 * (stiffen - 1.0)).exp();
    dep_total / (1.0 + 0.3 * stiffen.ln()) * (1.0 + contrast * (2.0 * band - 1.0))
}

/// Clump number `b0`'s height, keyed on the stroke's noise identity where it has one.
#[inline(always)]
pub(crate) fn clump(sf: &Surf, b0: i64, id: u32) -> f32 { hash2(b0, sf.noise.unwrap_or(id) as i64, 0x51C0) }

/// Tacky paint's grab, keyed on the place on a stereo pair's reference canvas.
///
/// # Safety
/// `sf.warp` is null or the canvas's own, alive for the stroke.
#[inline(always)]
pub(crate) unsafe fn stick(sf: &Surf, b: (f32, f32), rb: f32, seed: u64, tack: f32) -> f32 {
    let (x, y) = if sf.warp.is_null() { b } else { unsafe { (*sf.warp).map(b.0, b.1) } };
    crate::drying::stick(x, y, rb, seed, tack)
}

/// What the canvas gets of a deposit `dep` the hair loses: with a world arc (`Surf::travel`) the load
/// runs down by world travel and is laid per canvas length, so one stroke seen by two eyes lies as
/// thick at matching places in both.
#[inline(always)]
pub(crate) fn laid(sf: &Surf, dep: f32, liquid: f32) -> f32 {
    if sf.travel == 1.0 { dep } else { (dep / sf.travel.max(1e-3)).min(liquid * 0.95) }
}

/// The world arc at each point of a densified `path` (whose canvas arc is `arc`), pixels: the
/// caller's `world`, given at each of `pts`, carried along in proportion; `arc` itself without one.
pub(crate) fn world_along(pts: &[(f32, f32)], world: Option<&[f32]>, arc: &[f32]) -> Vec<f32> {
    let Some(w) = world.filter(|w| w.len() == pts.len() && pts.len() >= 2) else { return arc.to_vec() };
    let mut a = vec![0.0f32; pts.len()];
    for i in 1..pts.len() { a[i] = a[i - 1] + ((pts[i].0 - pts[i - 1].0).powi(2) + (pts[i].1 - pts[i - 1].1).powi(2)).sqrt(); }
    let (a_tot, tot) = (a[a.len() - 1].max(1e-6), arc[arc.len() - 1].max(1e-6));
    arc.iter().map(|&x| super::interp(&a, w, x / tot * a_tot) - w[0]).collect()
}

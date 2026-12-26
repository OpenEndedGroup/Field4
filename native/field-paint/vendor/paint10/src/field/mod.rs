//! Field's additions to the crate (see `VENDORED.md` beside `Cargo.toml`). The crate itself is
//! claude-paint's `paint`, by alice (https://github.com/aliceisjustplaying/claude-paint, MIT); what
//! is in this module is Field's.
//!
//! Everything here is new code, not upstream's: it uses the crate's internals where it has to
//! (a held brush's bristles are crate-private), and otherwise only touches upstream files through
//! the hooks `VENDORED.md` lists.

pub mod state;
pub mod aqueous;
pub mod watercolor;
pub mod bristles;
pub mod warp;
pub mod squish;
pub mod fingers;
pub(crate) mod hooks;
mod clumping_before;
#[cfg(test)]
mod tool_checks;

impl crate::Canvas {
    /// Key the next stroke's noise (the hand's shake, the knife's tears, stiff paint's clumping) on
    /// `noise` instead of on its place in the order of strokes, so that a stroke painted with the same
    /// noise on two canvases (a stereo pair) shakes, tears and clumps alike on both. The next drag,
    /// touch, knife pull or segmented stroke takes it.
    pub fn set_stroke_noise(&mut self, noise: u32) {
        self.stroke_noise = Some(noise);
    }

    /// Give the next stroke its length along itself in the world, mm, at each of its input points
    /// (non-decreasing): see `Canvas::stroke_arc`.
    pub fn set_stroke_arc(&mut self, arc_mm: Vec<f32>) {
        self.stroke_arc = Some(arc_mm);
    }

    /// The next stroke's world arc, taken, as pixels of this canvas, if it has one point for each of
    /// the stroke's `n` input points.
    pub(crate) fn take_arc_px(&mut self, n: usize) -> Option<Vec<f32>> {
        let s = self.f.scale;
        self.take_arc_units(n).map(|a| a.iter().map(|v| v * s).collect())
    }

    /// The next stroke's world arc, taken, as canvas units, if it has one point for each of the
    /// stroke's `n` input points.
    pub fn take_arc_units(&mut self, n: usize) -> Option<Vec<f32>> {
        let a = self.stroke_arc.take()?;
        if a.len() != n || a.iter().any(|v| !v.is_finite()) {
            return None;
        }
        let k = 1.0 / self.mm_per_unit;
        Some(a.iter().map(|v| v * k).collect())
    }
}

/// `y` at `x` on the piecewise-linear curve through (`xs`, `ys`) (`xs` non-decreasing), held at its
/// ends.
pub(crate) fn interp(xs: &[f32], ys: &[f32], x: f32) -> f32 {
    let n = xs.len();
    if n == 0 {
        return x;
    }
    if x <= xs[0] {
        return ys[0];
    }
    if x >= xs[n - 1] {
        return ys[n - 1];
    }
    let i = xs.partition_point(|&v| v <= x).max(1);
    let (x0, x1) = (xs[i - 1], xs[i]);
    let f = if x1 > x0 { (x - x0) / (x1 - x0) } else { 0.0 };
    ys[i - 1] + (ys[i] - ys[i - 1]) * f
}

impl crate::Canvas {
    /// The wet paint at canvas place (`x`, `y`) as shares of the tubes it was mixed from (indices
    /// into the palette that mixed them), largest first: empty where the paint carries no record
    /// (`Palette::carried_paint`) or there is none.
    pub fn wet_parts_at(&self, x: f32, y: f32) -> Vec<(usize, f32)> {
        let f = self.f;
        let (px, py) = ((x * f.scale).floor() as isize - f.x0 as isize, (y * f.scale).floor() as isize - f.y0 as isize);
        if px < 0 || py < 0 || px as usize >= f.w || py as usize >= f.h {
            return vec![];
        }
        let i = py as usize * f.w + px as usize;
        if self.wet.vol[i] <= 1e-5 {
            return vec![];
        }
        shares(&self.wet.lat[i].parts)
    }

    /// Give a sheet of one of Field's watercolour papers the pores that hold pastel, `porosity` 0..1
    /// of it air: the fine tooth upstream makes for a sheet of its own paper, without its relief,
    /// which the watercolour paper has already (`watercolor::emboss`).
    pub fn give_tooth(&mut self, porosity: f32, seed: u64) {
        let p = crate::paper::Paper { porosity, felt: None, ..crate::paper::Paper::drawing(seed) };
        self.micro = crate::paper::lay(&p, self.f.x0, self.f.y0, self.f.w, self.f.h, self.px_mm()).micro;
    }

    /// Where a pastel touches a flat sheet, mm from the middle of its end: `x` toward the azimuth it
    /// leans to, `y` across. Upstream's stroke carries the middle of the end along the path, but a
    /// leaning stick rubs on its rim, and one laid flat along its length, well to the side.
    pub fn stick_rests(stick: &crate::pastel::Stick, force: f32, alt: f32, roll: f32) -> (f32, f32) {
        use crate::pastel::{seat_overlap, Pose, Section, StrokePoint};
        let r = match stick.section { Section::Round { d_mm } => 0.5 * d_mm, Section::Square { side_mm } => 0.71 * side_mm };
        let probe = |half: f32| {
            let c = crate::Canvas::new_window(300, 1.0, [1.0; 3], None).with_size_mm(2.0 * half);
            let (w, px) = (c.f.w, c.px_mm());
            let (mut sum, mut x, mut y) = (0.0f32, 0.0, 0.0);
            let at = StrokePoint { x: 500.0, y: 500.0, pose: Pose { force, alt, az: 0.0, roll }, speed: 80.0 };
            if let Some(s) = c.seat_stick(stick, &at) {
                for (&(i, b), &(h, mu, k)) in s.under.iter().zip(&s.surf) {
                    let o = seat_overlap(h - b * 1000.0 + s.delta, mu, k, stick.hardness);
                    if o > 0.0 {
                        sum += o;
                        x += o * (((i % w) as f32 + 0.5) * px - half);
                        y += o * (((i / w) as f32 + 0.5) * px - half);
                    }
                }
            }
            if sum > 0.0 { (x / sum, y / sum) } else { (0.0, 0.0) }
        };
        let far = probe(stick.length_mm + r + 1.0);
        if far.0.hypot(far.1) < 2.0 * r { probe(2.5 * r + 1.0) } else { far }
    }

    /// The pores of a sheet that isn't upstream's paper, µm a pixel: what its checkpoint leaves out.
    pub fn tooth(&self) -> Option<&[f32]> {
        (self.paper.is_none() && !self.micro.is_empty()).then_some(&self.micro[..])
    }

    pub fn set_tooth(&mut self, micro: Vec<f32>) -> Result<(), String> {
        if micro.len() != self.f.w * self.f.h || micro.iter().any(|m| !(m.is_finite() && *m >= 0.0)) {
            return Err("a paper's tooth that doesn't fit its sheet".into());
        }
        self.micro = micro;
        Ok(())
    }

    /// Whether this canvas is a sheet of drawing paper (`with_paper`).
    pub fn is_paper(&self) -> bool {
        self.paper.is_some()
    }
}

/// Pigment parts as shares that sum to 1, largest first.
pub fn shares(parts: &[(usize, f32)]) -> Vec<(usize, f32)> {
    let total: f32 = parts.iter().map(|p| p.1).sum();
    if total <= 0.0 {
        return vec![];
    }
    let mut v: Vec<(usize, f32)> = parts.iter().map(|&(i, a)| (i, a / total)).collect();
    v.sort_by(|a, b| b.1.total_cmp(&a.1));
    v
}

// ---- what Field uses of the older engine's crate and upstream has since dropped ----------------

impl crate::Style {
    /// Oil on coarse canvas over a red-brown ground, 1714 mm wide unless resized (upstream had it
    /// until engine 7).
    pub fn oil_red_ground() -> Self {
        use crate::color::hex;
        use crate::style::{Apply, Ground};
        let g = |c, hiding, um, stiff, apply| Ground { paint: None, color: hex(c), hiding, um, stiff, apply, absorbent: 0.0 };
        crate::Style {
            width_mm: 1714.0,
            linen: crate::Linen { warp_per_cm: 12.0, weft_per_cm: 11.0, ..crate::Linen::fine(1) },
            ground: vec![
                g("#b0583a", 0.85, 110.0, 0.25, Apply::Knife { texture: 0.35 }),
                g("#c9ad8a", 0.8, 70.0, 0.3, Apply::Knife { texture: 0.3 }),
                g("#d8c7ab", 0.8, 30.0, 0.5, Apply::Roller),
            ],
            palette: crate::Palette::smalt_box(),
            ..Self::oil()
        }
    }
}

/// Hatching across `m` where it is over a half.
pub fn hatch_marks(m: &crate::Mask, angle: f32, spacing: f32, length: f32, pressure: f32, seed: u64) -> Vec<crate::graphite::Mark> {
    crate::graphite::hatch_marks_graded(m, angle, spacing, length, pressure, false, seed)
}

/// Colours mixed by averaging their K/S at each wavelength, weighted; the mixture's masstone.
pub fn mix_ks(colors: &[(crate::Rgb, f32)]) -> crate::Rgb {
    use crate::spectral::{from_rgb, km, ks, to_rgb, Spectrum};
    let total: f32 = colors.iter().map(|p| p.1).sum();
    let sp: Vec<(Spectrum, f32)> = colors.iter().map(|&(c, w)| (from_rgb(c), w)).collect();
    let r: Spectrum = std::array::from_fn(|i| km(sp.iter().map(|(s, w)| ks(s[i]) * w).sum::<f32>() / total.max(1e-12)));
    to_rgb(&r)
}

#[cfg(test)]
mod tooth_tests {
    use crate::pastel::{Pose, Stick, StrokePoint};
    use crate::Canvas;

    /// Six passes of a soft stick, 2 N on its edge, over a watercolour paper's relief.
    fn laid(tooth: Option<f32>) -> f32 {
        let paper = super::aqueous::Paper::cold_press();
        let mut c = Canvas::new(300, 2.0, paper.color).with_size_mm(100.0).with_engine(10);
        let f = c.frame();
        let w = super::aqueous::Water::new(paper, f.w, f.h, c.px_mm(), 3);
        super::watercolor::emboss(&mut c, &w.relief);
        if let Some(p) = tooth { c.give_tooth(p, 3); }
        let mut s = Stick::round([0.1, 0.2, 0.6], 0.75, 12.0);
        let pts: Vec<StrokePoint> = (0..60).map(|k| StrokePoint {
            x: 150.0 + 11.0 * k as f32, y: 250.0, pose: Pose { force: 2.0, alt: 1.0, az: 0.6, roll: 0.0 }, speed: 80.0,
        }).collect();
        (0..6).map(|_| c.stick_stroke(&mut s, &pts).volume_mm3).sum()
    }

    #[test]
    fn a_tooth_holds_more_pastel_and_a_more_open_one_more_still() {
        let (bare, hot, rough) = (laid(None), laid(Some(0.5)), laid(Some(0.65)));
        assert!(hot > 1.3 * bare, "with a tooth {hot} mm³, without {bare}");
        assert!(rough > 1.1 * hot, "open {rough} mm³, close {hot}");
    }

    #[test]
    fn a_stick_rests_on_its_rim_or_along_its_side() {
        use std::f32::consts::FRAC_PI_2;
        let s = Stick::round([0.0; 3], 0.75, 12.0);
        let rests = |alt: f32| Canvas::stick_rests(&s, 2.0, alt, 0.0);
        let (upright, leaning, flat) = (rests(FRAC_PI_2), rests(1.0), rests(0.0));
        assert!(upright.0.hypot(upright.1) < 0.5, "upright {upright:?}");
        assert!(leaning.0 > 3.5 && leaning.0 < 6.0 && leaning.1.abs() < 0.5, "leaning {leaning:?}");
        assert!((flat.0.abs() - 0.5 * s.length_mm).abs() < 2.0 && flat.1.abs() < 0.5, "flat {flat:?}");
    }
}

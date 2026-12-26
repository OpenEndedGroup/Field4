//! Exact snapshots of what a painter holds — a brush with paint in each bristle, a knife's bead, a
//! rag — so a studio can save its tools with the canvas and put them back as they were.
//!
//! The format is little-endian binary: a four-byte tag (`FPB2` brush, `FPK2` knife, `FPR2` rag),
//! then every field in declaration order. Nothing is rounded: a restored tool continues exactly as
//! the original would have.
//!
//! A paint's latent is written whole: its colour (`LAT` floats), its pigment parts (a count, then
//! index and amount), and its retained layers (a count, then each layer's share, latent and
//! properties), the way `checkpoint.rs` keeps a pixel's.
//!
//! Version 1 (`FPB1`, `FPK1`, `FPR1`) is the engine 5 library's (`vendor/paint`): Mixbox's 7-float
//! latent with 5 properties. That library still ships and still reads them, so this one refuses them
//! by name instead of guessing at a conversion.

use crate::bristle::{Bristle, Held, Kind, Knife, Tool};
use crate::rag::{Mobile, Rag};
use crate::mixer::Model;
use crate::wet::{LAT, Latent, Layer, Prop};

/// How deep retained layers may nest in a written latent, and how many parts or layers one may name:
/// a corrupt state is refused rather than allocated.
const MAX_DEPTH: usize = 4;
const MAX_COUNT: u64 = 1 << 20;

struct W(Vec<u8>);

impl W {
    fn f(&mut self, v: f32) {
        self.0.extend_from_slice(&v.to_le_bytes());
    }
    fn d(&mut self, v: f64) {
        self.0.extend_from_slice(&v.to_le_bytes());
    }
    fn u(&mut self, v: u64) {
        self.0.extend_from_slice(&v.to_le_bytes());
    }
    fn b(&mut self, v: bool) {
        self.0.push(v as u8);
    }
    fn fs(&mut self, v: &[f32]) {
        v.iter().for_each(|&x| self.f(x));
    }
    fn lat(&mut self, l: &Latent) {
        self.fs(&l.color);
        self.u(l.parts.len() as u64);
        for &(i, a) in &l.parts {
            self.u(i as u64);
            self.f(a);
        }
        self.u(l.layers.len() as u64);
        for layer in &l.layers {
            self.f(layer.share);
            self.lat(&layer.lat);
            self.fs(&layer.hide);
        }
    }
}

struct R<'a>(&'a [u8], usize);

impl R<'_> {
    fn take(&mut self, n: usize) -> Result<&[u8], String> {
        let s = self.0.get(self.1..self.1 + n).ok_or("truncated tool state")?;
        self.1 += n;
        Ok(s)
    }
    fn f(&mut self) -> Result<f32, String> {
        Ok(f32::from_le_bytes(self.take(4)?.try_into().unwrap()))
    }
    fn d(&mut self) -> Result<f64, String> {
        Ok(f64::from_le_bytes(self.take(8)?.try_into().unwrap()))
    }
    fn u(&mut self) -> Result<u64, String> {
        Ok(u64::from_le_bytes(self.take(8)?.try_into().unwrap()))
    }
    fn b(&mut self) -> Result<bool, String> {
        Ok(self.take(1)?[0] != 0)
    }
    fn count(&mut self, what: &str) -> Result<usize, String> {
        let n = self.u()?;
        if n > MAX_COUNT {
            return Err(format!("{n} {what} in tool state"));
        }
        Ok(n as usize)
    }
    fn lat(&mut self) -> Result<Latent, String> {
        self.lat_at(0)
    }
    fn lat_at(&mut self, depth: usize) -> Result<Latent, String> {
        if depth > MAX_DEPTH {
            return Err("paint layers nested too deep in tool state".into());
        }
        let mut color = [0.0; LAT];
        for v in &mut color {
            *v = self.f()?;
        }
        let mut l = Latent::from_color(color);
        for _ in 0..self.count("pigment parts")? {
            let (i, a) = (self.u()? as usize, self.f()?);
            if !a.is_finite() || a < 0.0 || l.parts.iter().any(|p| p.0 == i) {
                return Err("invalid pigment part in tool state".into());
            }
            l.parts.push((i, a));
        }
        for _ in 0..self.count("paint layers")? {
            let share = self.f()?;
            let lat = self.lat_at(depth + 1)?;
            let hide = self.prop()?;
            l.layers.push(Layer { share, lat, hide });
        }
        Ok(l)
    }
    fn prop(&mut self) -> Result<Prop, String> {
        let mut h = [0.0; 10];
        for v in &mut h {
            *v = self.f()?;
        }
        Ok(h)
    }
    /// Check the tag of a `kind` state (B brush, K knife, R rag), version 2.
    fn tag(&mut self, kind: u8) -> Result<(), String> {
        let got = self.take(4)?;
        match (got[..3] == [b'F', b'P', kind], got[3]) {
            (true, b'2') => Ok(()),
            (true, b'1') => Err(format!("a FP{}1 state is the engine 5 library's: open it with that one", kind as char)),
            _ => Err(format!("not a FP{}2 state (tag {:?})", kind as char, String::from_utf8_lossy(got))),
        }
    }
    /// Which pigment mixer the paint was mixed with.
    fn model(&mut self) -> Result<Model, String> {
        let m = self.take(1)?[0];
        Model::try_from(m).map_err(|e| format!("{e} {m} in tool state"))
    }
    fn end(&self) -> Result<(), String> {
        if self.1 != self.0.len() {
            return Err(format!("{} bytes after the tool state", self.0.len() - self.1));
        }
        Ok(())
    }
}

fn kind_code(k: Kind) -> u64 {
    match k {
        Kind::Round => 0,
        Kind::Flat => 1,
        Kind::Filbert => 2,
        Kind::Fan => 3,
        Kind::Rigger => 4,
        Kind::Blender => 5,
    }
}

fn kind_of(c: u64) -> Result<Kind, String> {
    Ok(match c {
        0 => Kind::Round,
        1 => Kind::Flat,
        2 => Kind::Filbert,
        3 => Kind::Fan,
        4 => Kind::Rigger,
        5 => Kind::Blender,
        k => return Err(format!("unknown brush kind {k} in tool state")),
    })
}

fn write_tool(w: &mut W, t: &Tool) {
    w.u(kind_code(t.kind));
    w.f(t.width);
    w.u(t.bristles as u64);
    w.fs(&[t.length, t.stiffness, t.hair, t.run, t.lay, t.pickup, t.push, t.splay, t.ragged, t.point, t.tooth]);
}

fn read_tool(r: &mut R) -> Result<Tool, String> {
    let kind = kind_of(r.u()?)?;
    let width = r.f()?;
    let bristles = r.u()? as usize;
    Ok(Tool {
        kind,
        width,
        bristles,
        length: r.f()?,
        stiffness: r.f()?,
        hair: r.f()?,
        run: r.f()?,
        lay: r.f()?,
        pickup: r.f()?,
        push: r.f()?,
        splay: r.f()?,
        ragged: r.f()?,
        point: r.f()?,
        tooth: 0.0,
    })
}

impl Held {
    /// The brush, bristle by bristle (`FPB2`).
    pub fn write_state(&self) -> Vec<u8> {
        let mut w = W(b"FPB2".to_vec());
        write_tool(&mut w, &self.tool);
        w.b(self.shows_solvent);
        w.b(self.shows_oil);
        w.b(self.shows_packing);
        w.0.push(self.model.into());
        w.f(self.pastel_mg);
        w.u(self.bristles.len() as u64);
        for b in &self.bristles {
            w.fs(&[b.rx, b.ry, b.len, b.thresh, b.bend.0, b.bend.1]);
            w.u(b.seed);
            for p in b.prev {
                w.b(p.is_some());
                let (x, y) = p.unwrap_or((0.0, 0.0));
                w.fs(&[x, y]);
            }
            w.f(b.vol);
            w.lat(&b.lat);
            w.fs(&b.hide);
            w.f(b.cure);
            w.f(b.solvent);
        }
        w.0
    }

    /// A brush written by `write_state`.
    pub fn read_state(bytes: &[u8]) -> Result<Held, String> {
        let mut r = R(bytes, 0);
        r.tag(b'B')?;
        let mut tool = read_tool(&mut r)?;
        tool.tooth = r.f()?;
        let (shows_solvent, shows_oil, shows_packing) = (r.b()?, r.b()?, r.b()?);
        let (model, pastel_mg) = (r.model()?, r.f()?);
        let n = r.u()? as usize;
        if n > 1_000_000 {
            return Err(format!("{n} bristles in tool state"));
        }
        let mut bristles = Vec::with_capacity(n);
        for _ in 0..n {
            let (rx, ry, len, thresh) = (r.f()?, r.f()?, r.f()?, r.f()?);
            let bend = (r.f()?, r.f()?);
            let seed = r.u()?;
            let mut prev = [None, None];
            for p in &mut prev {
                let some = r.b()?;
                let xy = (r.f()?, r.f()?);
                *p = some.then_some(xy);
            }
            bristles.push(Bristle { rx, ry, len, thresh, bend, seed, prev, vol: r.f()?, lat: r.lat()?, hide: r.prop()?, cure: r.f()?, solvent: r.f()? });
        }
        r.end()?;
        tool.validate()?;
        Ok(Held { tool, bristles, shows_solvent, shows_oil, shows_packing, model, pastel_mg })
    }
}

impl Knife {
    /// The blade and its bead (`FPK2`).
    pub fn write_state(&self) -> Vec<u8> {
        let mut w = W(b"FPK2".to_vec());
        w.fs(&[self.width, self.vol, self.solvent]);
        w.lat(&self.lat);
        w.fs(&self.hide);
        w.f(self.cure);
        w.b(self.shows_packing);
        w.b(self.spectral_films);
        w.0.push(self.model.into());
        w.0
    }

    /// A knife written by `write_state`.
    pub fn read_state(bytes: &[u8]) -> Result<Knife, String> {
        let mut r = R(bytes, 0);
        r.tag(b'K')?;
        let k = Knife {
            width: r.f()?, vol: r.f()?, solvent: r.f()?, lat: r.lat()?, hide: r.prop()?, cure: r.f()?,
            shows_packing: r.b()?, spectral_films: r.b()?, model: r.model()?,
        };
        r.end()?;
        Ok(k)
    }
}

/// A rag (`FPR2`). Every field of a `Rag` is public; this is here so all tools save one way.
pub fn write_rag(g: &Rag) -> Vec<u8> {
    let mut w = W(b"FPR2".to_vec());
    w.fs(&[g.width, g.load, g.soaked, g.damp]);
    w.d(g.wet_at);
    w.u(g.fold as u64);
    w.u(g.seed);
    w.d(g.solvent_mm3);
    let m = &g.mobile;
    w.f(m.mm3);
    w.lat(&m.lat);
    w.fs(&m.hide);
    w.fs(&[m.cure, m.solv_mm3]);
    w.d(m.at_min);
    w.d(m.at_secs);
    w.0
}

/// A rag written by `write_rag`.
pub fn read_rag(bytes: &[u8]) -> Result<Rag, String> {
    let mut r = R(bytes, 0);
    r.tag(b'R')?;
    let (width, load, soaked, damp) = (r.f()?, r.f()?, r.f()?, r.f()?);
    let wet_at = r.d()?;
    let fold = r.u()? as u32;
    let seed = r.u()?;
    let solvent_mm3 = r.d()?;
    let mobile = Mobile { mm3: r.f()?, lat: r.lat()?, hide: r.prop()?, cure: r.f()?, solv_mm3: r.f()?, at_min: r.d()?, at_secs: r.d()? };
    r.end()?;
    Ok(Rag { width, load, soaked, damp, wet_at, fold, seed, solvent_mm3, mobile })
}

impl Held {
    /// The paint the brush carries, as one colour (linear RGB, mixed by volume across the bristles
    /// the way paint mixes) and its volume in the crate's units (coats × square units); None when
    /// the brush is clean.
    pub fn carried_paint(&self) -> Option<(crate::Rgb, f32)> {
        let vol: f32 = self.bristles.iter().map(|b| b.vol).sum();
        if vol <= 1e-9 {
            return None;
        }
        let mut lat = [0.0f32; LAT];
        for b in &self.bristles {
            for (l, &v) in lat.iter_mut().zip(b.lat.color.iter()) {
                *l += v * b.vol / vol;
            }
        }
        Some((self.model.decode(&lat), vol))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::{Canvas, Gesture, Paint};

    #[test]
    fn a_dirty_brush_restored_paints_exactly_as_the_original() {
        let mut c = Canvas::new(200, 1.0, [1.0, 1.0, 1.0]);
        let mut h = Held::new(Tool::filbert(30.0), 9).with_engine(c.engine());
        h.load(Paint::body([0.6, 0.1, 0.05]), 1.0);
        c.drag(&mut h, &Gesture::new(vec![(100.0, 300.0), (800.0, 600.0)]), None);
        let mut copy = Held::read_state(&h.write_state()).unwrap();
        assert_eq!(format!("{h:?}"), format!("{copy:?}"));
        let (mut a, mut b) = (c.clone(), c);
        let g = Gesture::new(vec![(100.0, 700.0), (900.0, 200.0)]);
        a.drag(&mut h, &g, None);
        b.drag(&mut copy, &g, None);
        assert_eq!(a.seen(), b.seen());
    }

    #[test]
    fn knife_and_rag_round_trip() {
        let mut k = Knife::new(40.0);
        k.load(Paint::body([0.2, 0.3, 0.6]), 0.5);
        let k2 = Knife::read_state(&k.write_state()).unwrap();
        assert_eq!(format!("{k:?}"), format!("{k2:?}"));
        let mut g = Rag::new(50.0, 3);
        g.load = 0.3;
        g.mobile.mm3 = 0.2;
        assert_eq!(read_rag(&write_rag(&g)).unwrap(), g);
        assert!(Held::read_state(&write_rag(&g)).is_err());
    }

    /// Engine 9's paint: a pile of two tubes carries its pigment parts, and a canvas with the glaze
    /// film keeps retained layers; a brush and a knife holding it come back whole.
    #[test]
    fn pigment_parts_and_layers_round_trip() {
        let mut palette = crate::Palette::new("state", crate::palette::catalog());
        palette.engine = 9;
        palette.glaze_film = true;
        palette.carried_paint = true;
        let tube = |n: &str| palette.tubes.iter().position(|t| t.name == n).unwrap();
        let paint = palette.pile(vec![(tube("bone black"), 0.3), (tube("lead white"), 0.7)]).paint(0.1);
        let mut c = Canvas::new(200, 1.0, [1.0, 1.0, 1.0]).with_engine(9);
        let mut h = Held::new(Tool::filbert(30.0), 9).with_engine(9);
        h.load(paint.clone(), 1.0);
        c.drag(&mut h, &Gesture::new(vec![(100.0, 300.0), (800.0, 600.0)]), None);
        assert!(h.bristles.iter().any(|b| !b.lat.parts.is_empty()), "the brush should carry pigment parts");
        let mut copy = Held::read_state(&h.write_state()).unwrap();
        assert_eq!(format!("{h:?}"), format!("{copy:?}"));
        for (a, b) in h.bristles.iter().zip(&copy.bristles) {
            assert!(a.lat == b.lat && a.hide == b.hide);
        }
        let (mut a, mut b) = (c.clone(), c);
        let g = Gesture::new(vec![(100.0, 700.0), (900.0, 200.0)]);
        a.drag(&mut h, &g, None);
        b.drag(&mut copy, &g, None);
        assert_eq!(a.seen(), b.seen());

        let mut k = Knife::new(40.0).with_engine(9);
        k.load(paint, 0.5);
        assert!(!k.lat.parts.is_empty());
        let k2 = Knife::read_state(&k.write_state()).unwrap();
        assert!(k.lat == k2.lat && k.hide == k2.hide && k.model == k2.model);
        assert_eq!(format!("{k:?}"), format!("{k2:?}"));

        // a layered latent (as a skimmed pixel's) survives the trip too
        let mut layered = k.clone();
        layered.lat.layers = vec![Layer { share: 0.4, lat: k.lat.clone(), hide: k.hide }, Layer { share: 0.6, lat: Latent::default(), hide: k.hide }];
        assert!(Knife::read_state(&layered.write_state()).unwrap().lat == layered.lat);
    }

    /// The engine 5 library's states are refused by name, and so are a mixer and a tag nobody wrote.
    #[test]
    fn other_versions_are_refused() {
        let h = Held::new(Tool::round_sable(12.0), 4).with_engine(10);
        let good = h.write_state();
        assert_eq!(Held::read_state(&good).unwrap().model, Model::Ten);
        let mut old = good.clone();
        old[3] = b'1';
        assert!(Held::read_state(&old).unwrap_err().contains("engine 5 library"));
        old[3] = b'7';
        assert!(Held::read_state(&old).unwrap_err().contains("not a FPB2"));
        let k = Knife::new(40.0).with_engine(10).write_state();
        let mut bad = k.clone();
        *bad.last_mut().unwrap() = 9;
        assert!(Knife::read_state(&bad).unwrap_err().contains("unknown pigment mixer"));
        assert!(Knife::read_state(&k[..k.len() - 1]).is_err());
    }
}

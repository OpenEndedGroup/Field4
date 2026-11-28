//! A command-line-shaped WebAssembly face for springrep, the exact B-rep kernel by Springcraft
//! (<https://github.com/springcraft-ai/springrep>, MIT OR Apache-2.0; used under MIT).
//!
//! The host writes one command as UTF-8 text into a buffer it got from `sr_alloc`, calls
//! `sr_exec`, and reads the reply from `sr_reply_ptr` / `sr_reply_len`. A reply starts with `O`
//! (ok) or `E` (error) and continues with text, except `mesh`, whose ok reply is binary: u32
//! vertex count, u32 triangle count, f32 xyz per vertex, u32 abc per triangle, u32 face index per
//! triangle, all little-endian. Solids live in a handle table and are named by integer handles.

use std::cell::RefCell;
use std::collections::HashMap;

use springrep::blend::{chamfer, fillet};
use springrep::boolean::{difference, intersection, union};
use springrep::math::{Frame, Vec2, Vec3};
use springrep::mesh::{MeshOptions, tessellate};
use springrep::profile::Profile;
use springrep::sweep::extrude;
use springrep::topo::Brep;
use springrep::{check, measure, primitive, step};

thread_local! {
    static SOLIDS: RefCell<HashMap<u32, Brep>> = RefCell::new(HashMap::new());
    static NEXT: RefCell<u32> = const { RefCell::new(1) };
    static REPLY: RefCell<Vec<u8>> = const { RefCell::new(Vec::new()) };
}

#[unsafe(no_mangle)]
pub extern "C" fn sr_alloc(len: u32) -> *mut u8 {
    let mut v = vec![0u8; len as usize];
    let p = v.as_mut_ptr();
    std::mem::forget(v);
    p
}

#[unsafe(no_mangle)]
pub extern "C" fn sr_free(ptr: *mut u8, len: u32) {
    unsafe { drop(Vec::from_raw_parts(ptr, len as usize, len as usize)) }
}

#[unsafe(no_mangle)]
pub extern "C" fn sr_reply_ptr() -> *const u8 {
    REPLY.with(|r| r.borrow().as_ptr())
}

#[unsafe(no_mangle)]
pub extern "C" fn sr_reply_len() -> u32 {
    REPLY.with(|r| r.borrow().len() as u32)
}

/// Runs the command in `ptr[..len]` and leaves its reply for `sr_reply_ptr`; returns 1 on ok.
#[unsafe(no_mangle)]
pub extern "C" fn sr_exec(ptr: *const u8, len: u32) -> u32 {
    let bytes = unsafe { std::slice::from_raw_parts(ptr, len as usize) };
    let (ok, body) = match std::str::from_utf8(bytes) {
        Ok(text) => match run(text) {
            Ok(body) => (true, body),
            Err(e) => (false, e.into_bytes()),
        },
        Err(_) => (false, b"command is not UTF-8".to_vec()),
    };
    REPLY.with(|r| {
        let mut r = r.borrow_mut();
        r.clear();
        r.push(if ok { b'O' } else { b'E' });
        r.extend_from_slice(&body);
    });
    ok as u32
}

struct Args<'a> {
    it: std::str::SplitWhitespace<'a>,
}

impl<'a> Args<'a> {
    fn word(&mut self) -> Result<&'a str, String> {
        self.it.next().ok_or_else(|| "missing argument".to_string())
    }
    fn f(&mut self) -> Result<f64, String> {
        let w = self.word()?;
        w.parse().map_err(|_| format!("not a number: {w}"))
    }
    fn u(&mut self) -> Result<u32, String> {
        let w = self.word()?;
        w.parse().map_err(|_| format!("not a count: {w}"))
    }
    fn v3(&mut self) -> Result<Vec3, String> {
        Ok(Vec3::new(self.f()?, self.f()?, self.f()?))
    }
    fn rest(&mut self) -> Vec<&'a str> {
        self.it.by_ref().collect()
    }
}

fn store(b: Brep) -> Vec<u8> {
    let h = NEXT.with(|n| {
        let mut n = n.borrow_mut();
        let h = *n;
        *n += 1;
        h
    });
    SOLIDS.with(|s| s.borrow_mut().insert(h, b));
    h.to_string().into_bytes()
}

fn with<T>(h: u32, f: impl FnOnce(&Brep) -> Result<T, String>) -> Result<T, String> {
    SOLIDS.with(|s| match s.borrow().get(&h) {
        Some(b) => f(b),
        None => Err(format!("no solid {h}")),
    })
}

fn e(err: springrep::Error) -> String {
    err.to_string()
}

/// `origin` with its z axis along `z` and x axis along `x`.
fn frame(a: &mut Args) -> Result<Frame, String> {
    let origin = a.v3()?;
    let z = a.v3()?;
    let x = a.v3()?;
    Frame::new(origin, z, x).map_err(e)
}

fn run(text: &str) -> Result<Vec<u8>, String> {
    let mut a = Args { it: text.split_whitespace() };
    let op = a.word()?;
    match op {
        "version" => Ok(springrep::VERSION.as_bytes().to_vec()),
        // block <frame 9> sx sy sz feature
        "block" => {
            let fr = frame(&mut a)?;
            let size = a.v3()?;
            Ok(store(primitive::block(&fr, size, a.word()?).map_err(e)?))
        }
        "cylinder" => {
            let fr = frame(&mut a)?;
            let (r, h) = (a.f()?, a.f()?);
            Ok(store(primitive::cylinder(&fr, r, h, a.word()?).map_err(e)?))
        }
        "sphere" => {
            let fr = frame(&mut a)?;
            let r = a.f()?;
            Ok(store(primitive::sphere(&fr, r, a.word()?).map_err(e)?))
        }
        "torus" => {
            let fr = frame(&mut a)?;
            let (r0, r1) = (a.f()?, a.f()?);
            Ok(store(primitive::torus(&fr, r0, r1, a.word()?).map_err(e)?))
        }
        "cone" => {
            let fr = frame(&mut a)?;
            let (b, t, h) = (a.f()?, a.f()?, a.f()?);
            Ok(store(primitive::cone(&fr, b, t, h, a.word()?).map_err(e)?))
        }
        // extrude-rect <frame> cx cy w h height feature
        "extrude-rect" => {
            let fr = frame(&mut a)?;
            let p = Profile::rect(Vec2::new(a.f()?, a.f()?), a.f()?, a.f()?);
            let h = a.f()?;
            Ok(store(extrude(&p, &fr, h, a.word()?).map_err(e)?))
        }
        // extrude-circle <frame> cx cy diameter height feature
        "extrude-circle" => {
            let fr = frame(&mut a)?;
            let p = Profile::circle(Vec2::new(a.f()?, a.f()?), a.f()?);
            let h = a.f()?;
            Ok(store(extrude(&p, &fr, h, a.word()?).map_err(e)?))
        }
        // extrude-polygon <frame> height feature n x0 y0 ... ; edge i is named "e<i>"
        "extrude-polygon" => {
            let fr = frame(&mut a)?;
            let h = a.f()?;
            let feature = a.word()?;
            let n = a.u()? as usize;
            let mut pts = Vec::with_capacity(n);
            for _ in 0..n {
                pts.push(Vec2::new(a.f()?, a.f()?));
            }
            let names: Vec<String> = (0..n).map(|i| format!("e{i}")).collect();
            let refs: Vec<&str> = names.iter().map(String::as_str).collect();
            let p = Profile::polygon(&pts, &refs);
            Ok(store(extrude(&p, &fr, h, feature).map_err(e)?))
        }
        "union" | "difference" | "intersection" => {
            let (x, y) = (a.u()?, a.u()?);
            let out = with(x, |bx| {
                with(y, |by| {
                    match op {
                        "union" => union(bx, by),
                        "difference" => difference(bx, by),
                        _ => intersection(bx, by),
                    }
                    .map_err(e)
                })
            })?;
            Ok(store(out))
        }
        // fillet h radius feature faceA faceB [faceA faceB ...]
        "fillet" | "chamfer" => {
            let h = a.u()?;
            let r = a.f()?;
            let feature = a.word()?;
            let names = a.rest();
            if names.is_empty() || names.len() % 2 != 0 {
                return Err("fillet needs pairs of face names".into());
            }
            let pairs: Vec<(&str, &str)> = names.chunks(2).map(|c| (c[0], c[1])).collect();
            let out = with(h, |b| {
                if op == "fillet" { fillet(b, &pairs, r, feature) } else { chamfer(b, &pairs, r, feature) }.map_err(e)
            })?;
            Ok(store(out))
        }
        "measure" => {
            let h = a.u()?;
            with(h, |b| {
                let (area, volume) = measure::area_and_volume(b);
                Ok(format!("{volume:.6} {area:.6} {}", b.face_count()).into_bytes())
            })
        }
        "check" => {
            let h = a.u()?;
            with(h, |b| {
                let issues = check::check(b);
                let mut s = issues.len().to_string();
                for i in issues.iter().take(20) {
                    s.push('\n');
                    s.push_str(&i.message);
                }
                Ok(s.into_bytes())
            })
        }
        "step" => {
            let h = a.u()?;
            let name = a.word().unwrap_or("part");
            with(h, |b| step::write(b, name).map(String::into_bytes).map_err(e))
        }
        "step-read" => {
            // step-read feature <rest of text is the STEP file>
            let feature = a.word()?;
            let start = text.find(feature).map(|i| i + feature.len()).unwrap_or(text.len());
            Ok(store(step::read_part(text[start..].trim_start().as_bytes(), feature).map_err(e)?))
        }
        "mesh" => {
            let h = a.u()?;
            let tol = a.f()?;
            with(h, |b| {
                let m = tessellate(b, &MeshOptions::within(tol)).map_err(e)?;
                let mut out = Vec::with_capacity(8 + m.positions.len() * 12 + m.triangles.len() * 16);
                out.extend_from_slice(&(m.positions.len() as u32).to_le_bytes());
                out.extend_from_slice(&(m.triangles.len() as u32).to_le_bytes());
                for p in &m.positions {
                    for c in [p.x, p.y, p.z] {
                        out.extend_from_slice(&(c as f32).to_le_bytes());
                    }
                }
                for t in &m.triangles {
                    for c in t {
                        out.extend_from_slice(&c.to_le_bytes());
                    }
                }
                let mut face = vec![0u32; m.triangles.len()];
                for (i, (_, range)) in m.faces.iter().enumerate() {
                    for t in range.clone() {
                        face[t] = i as u32;
                    }
                }
                for f in face {
                    out.extend_from_slice(&f.to_le_bytes());
                }
                Ok(out)
            })
        }
        "free" => {
            let h = a.u()?;
            SOLIDS.with(|s| s.borrow_mut().remove(&h));
            Ok(Vec::new())
        }
        "count" => Ok(SOLIDS.with(|s| s.borrow().len()).to_string().into_bytes()),
        _ => Err(format!("unknown command {op}")),
    }
}

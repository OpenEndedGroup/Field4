//! (Field) What `Tool::validate` still refuses, and what it no longer does: Field refuses only values
//! that would break the simulation, not values outside the range a dial is meant for (`VENDORED.md`,
//! "dials past their range"). Upstream's own version of this test went when upstream trimmed
//! `tests.rs`; this one is Field's.

use crate::bristle::{Gesture, Held, Tool};
use crate::canvas::Canvas;
use crate::color::hex;
use crate::handling::Handling;
use crate::mask::Mask;
use crate::wet::Paint;

/// Tools that would break the simulation are rejected before they can paint:
/// a brush with no width or no bristles has no footprint to paint in.
#[test]
fn invalid_tools_are_rejected() {
    let t = Tool::round_sable(10.0);
    // (Field: only what would break the simulation is refused; a dial past its range is not,
    // `VENDORED.md`, "dials past their range")
    let bad: Vec<(&str, Tool)> = vec![
        ("length nan", Tool { length: f32::NAN, ..t.clone() }),
        ("width 0", Tool { width: 0.0, ..t.clone() }),
        ("width inf", Tool { width: f32::INFINITY, ..t.clone() }),
        ("bristles 0", Tool { bristles: 0, ..t.clone() }),
    ];
    for (name, tool) in [
        ("length<0", Tool { length: -1.0, ..t.clone() }),
        ("stiffness>1", Tool { stiffness: 1.5, ..t.clone() }),
        ("stiffness<0", Tool { stiffness: -0.1, ..t.clone() }),
        ("hair 0", Tool { hair: 0.0, ..t.clone() }),
        ("run 0", Tool { run: 0.0, ..t.clone() }),
        ("lay<0", Tool { lay: -1.0, ..t.clone() }),
        ("pickup>1", Tool { pickup: 2.0, ..t.clone() }),
        ("push<0", Tool { push: -0.1, ..t.clone() }),
        ("splay<0", Tool { splay: -3.0, ..t.clone() }),
        ("ragged<0", Tool { ragged: -1.0, ..t.clone() }),
    ] {
        assert!(tool.validate().is_ok(), "{name} refused");
    }
    for (name, tool) in &bad {
        assert!(tool.validate().is_err(), "{name} accepted");
    }
    for tool in [Tool::round_sable(1.0), Tool::hog_flat(8.0), Tool::filbert(4.0), Tool::fan(9.0), Tool::rigger(0.6), Tool::badger(30.0), Tool::stippler(2.0)] {
        tool.validate().unwrap();
    }
    // every painting entry point refuses them (before touching the canvas)
    let neg = Tool { width: 0.0, ..t };
    let entry = |f: &dyn Fn(&mut Canvas)| {
        let mut c = Canvas::new(100, 1.0, hex("#c8b89a"));
        let r = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| f(&mut c)));
        assert!(r.is_err_and(|e| e.downcast_ref::<String>().is_some_and(|s| s.contains("width > 0"))));
    };
    entry(&|c| {
        let mut h = Held::new(neg.clone(), 1);
        h.load(Paint::body(hex("#304060")), 1.0);
        c.drag(&mut h, &Gesture::line((400.0, 500.0), (500.0, 500.0)), None);
    });
    entry(&|c| c.touch(&mut Held::new(neg.clone(), 1), &crate::bristle::Touch::at(500.0, 500.0), None));
    entry(&|c| c.work(&Mask::from_fn(c.frame(), |_, _| 1.0), &Handling::new(neg.clone()), 1));
    entry(&|c| c.work(&Mask::from_fn(c.frame(), |_, _| 1.0), &Handling::new(Tool::filbert(10.0)).cut_in(neg.clone()), 1));
    entry(&|c| c.stipple(&Mask::from_fn(c.frame(), |_, _| 1.0), &crate::stipple::Stipple::new(neg.clone()), 1));
}

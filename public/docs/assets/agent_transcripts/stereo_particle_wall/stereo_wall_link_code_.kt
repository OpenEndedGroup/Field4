/*
The PCIe link between the cards, a GpuLink each way: `toB` carries the particles from card A to
card B, `toA` brings card B's eye back. Each direction carries one of them (about 28 GB/s each way
on this board's PCIe 5.0 x8).

A mirror is a pair of buffers, `.a` on the link's sending card and `.b` on its receiving card.
Every frame of the sender ends with `.a` on its way to `.b`, and the receiver draws from it `lag`
frames later, so that neither card waits for the trip. CUDA does the copies.
*/
import afield.cuda.GpuLink

prop<GpuLink>(toB)
prop<GpuLink>(toA)
prop<GpuLink.Mirror>(particles)
prop<GpuLink.Mirror>(rightPixels)

once.toB { GpuLink.between(cardA, cardB) }
// Two frames on the way back, so card A never waits for card B's newest eye.
once.toA { GpuLink.between(cardB, cardA, lag = 2) }

// The particles, written on card A (`particles.a`) and copied to card B (`particles.b`): a 16-byte
// header (the step they are at), then two vec4s a particle.
particles = toB.mirror("particles", 16L + particleCount * 32L)
// Card B's eye as packed pixels, written on card B (`rightPixels.a`), arriving on card A (`rightPixels.b`).
rightPixels = toA.mirror("rightEye", pixelBytes(eyeWidth, eyeHeight))

// Each eye image card B sends is stamped with the frame of card A whose particles it shows, so
// that card A can show it beside its own eye of that frame.
toA.stamp = { toB.frameSeenByB }

println("A to B: ${toB.path}, lag ${toB.lag}; B to A: ${toA.path}, lag ${toA.lag}")

#version 450
#include "particles/sketch"
#include "currents/river"

void spawn(vec2 at) {
    p.pos = at;
    p.radius = 0.75;
}

void eachPair(Particle other, Pair pair) {
}

void update() {
    // the dust has no weight: its velocity is the flow's, taken half a step ahead
    p.vel = river_velocity(river_carry(p.pos, dt * 0.5));
    // a grain that slips past the edge starts again anywhere, so the scatter stays even
    if (any(lessThan(p.pos, vec2(0.0))) || any(greaterThan(p.pos, world.size))) {
        p.pos = vec2(random(), random()) * world.size;
        p.vel = vec2(0.0);
    }

    // coloured by which way it is spinning, and brighter where it is fast
    float spin = river_vorticity(p.pos) / 12.0;
    float fast = clamp(length(p.vel) / 170.0, 0.0, 1.0);
    vec3 still = vec3(0.20, 0.27, 0.42);
    vec3 warm = vec3(1.00, 0.62, 0.20);
    vec3 cool = vec3(0.25, 0.80, 0.90);
    vec3 moving = mix(cool, warm, smoothstep(-0.5, 0.5, spin));
    p.color = vec4(mix(still, moving + 0.25 * fast, smoothstep(0.02, 0.5, fast)), 0.16 + 0.6 * fast);
}

void draw() {
}

#version 450
layout(location = 0) in vec2 domain;
layout(location = 0) out vec4 outColor;

// state.x: frames since the boundary last changed, state.y: walks per pixel per frame
// disk: centre x, centre y, radius, boundary value
layout(push_constant) uniform Push {
    vec4 state;
    vec4 disk;
} pc;

layout(set = 0, binding = 0) uniform sampler2D wosPrevious;

uint hash(uint x) {
    x ^= x >> 16u;
    x *= 0x7feb352du;
    x ^= x >> 15u;
    x *= 0x846ca68bu;
    x ^= x >> 16u;
    return x;
}

float random01(inout uint s) {
    s = hash(s);
    return float(s) / 4294967295.0;
}

// Distance to the nearest boundary and the Dirichlet value there. The domain is the square
// [-1, 1]^2: top edge held at 1, bottom at -1, sides at 0, with a hot disk (pc.disk) and a cold
// disk cut out of it.
vec2 closest(vec2 p) {
    vec2 best = vec2(1.0 - p.y, 1.0);
    if (p.y + 1.0 < best.x) best = vec2(p.y + 1.0, -1.0);
    if (p.x + 1.0 < best.x) best = vec2(p.x + 1.0, 0.0);
    if (1.0 - p.x < best.x) best = vec2(1.0 - p.x, 0.0);
    float hot = length(p - pc.disk.xy) - pc.disk.z;
    if (hot < best.x) best = vec2(hot, pc.disk.w);
    float cold = length(p - vec2(-0.45, 0.4)) - 0.15;
    if (cold < best.x) best = vec2(cold, -1.0);
    return best;
}

// One walk on spheres: jump to a random point on the largest empty circle until within epsilon
// of the boundary, and return the boundary value found there.
float walk(vec2 x, inout uint seed) {
    for (int i = 0; i < 64; i++) {
        vec2 c = closest(x);
        if (c.x < 1e-3) return c.y;
        float a = 6.2831853 * random01(seed);
        x += c.x * vec2(cos(a), sin(a));
    }
    return closest(x).y;
}

void main() {
    ivec2 px = ivec2(gl_FragCoord.xy);
    vec2 p = domain;
    int frame = int(pc.state.x);
    int walks = int(pc.state.y);

    uint seed = hash(uint(px.x) + 4099u * uint(px.y)) ^ hash(uint(frame) * 747796405u + 1u);
    float sum = 0.0;
    float sumSq = 0.0;
    for (int w = 0; w < walks; w++) {
        float u = walk(p, seed);
        sum += u;
        sumSq += u * u;
    }

    // The first frames after a change write fresh sums, so both halves of the ping-pong start from
    // zero; later frames add to the previous image. A never-written image can hold NaNs: drop those.
    vec4 previous = frame <= 2 ? vec4(0.0) : texelFetch(wosPrevious, px, 0);
    if (any(isnan(previous)) || any(isinf(previous))) previous = vec4(0.0);
    outColor = previous + vec4(sum, sumSq, 0.0, float(walks));
}

#version 450
layout(location = 0) in vec2 uv;
layout(location = 0) out vec4 color;
layout(push_constant) uniform Push {
    float angle; // of the camera around the ring, in radians
    float aspect;
    int steps; // the most a ray may take
} pc;

const float MISSED = -1.0;
const float GAVE_UP = -2.0;
const float SECTOR = 6.2831853 / 9.0; // nine stones to the ring
const float MISSING = 3.0; // gaps with no lintel
const float FALLEN = 6.0;
const vec3 SUN = normalize(vec3(-0.75, 0.24, -0.55));

float block(vec3 p, vec3 size, float corner) {
    vec3 d = abs(p) - size + corner;
    return length(max(d, 0.0)) + min(max(d.x, max(d.y, d.z)), 0.0) - corner;
}

// The distance from p to the nearest stone. Metres, more or less, with the water at y = 0.
float stones(vec3 p) {
    float ball = length(p - vec3(0.0, 0.8, 0.0)) - 4.4;
    if (ball > 0.4) {
        return ball;
    }

    float around = atan(p.z, p.x);
    float n = round(around / SECTOR);
    float turn = n * SECTOR;
    vec3 q = vec3(cos(turn) * p.x + sin(turn) * p.z, p.y, cos(turn) * p.z - sin(turn) * p.x);
    float d = block(q - vec3(3.4, 0.8, 0.0), vec3(0.26, 1.1, 0.5), 0.1);

    // a lintel across every gap but two, where the nearest is a neighbour's
    float gap = floor(around / SECTOR);
    if (gap == MISSING) {
        gap += around > (MISSING + 0.5) * SECTOR ? 1.0 : -1.0;
    }
    if (gap == FALLEN) {
        gap += around > (FALLEN + 0.5) * SECTOR ? 1.0 : -1.0;
    }
    float middle = (gap + 0.5) * SECTOR;
    vec3 r = vec3(cos(middle) * p.x + sin(middle) * p.z, p.y, cos(middle) * p.z - sin(middle) * p.x);
    return min(d, block(r - vec3(3.25, 2.04, 0.0), vec3(0.28, 0.16, 1.18), 0.07));
}

float walk(vec3 from, vec3 along) {
    float t = 0.03;
    for (int i = 0; i < pc.steps; i++) {
        vec3 p = from + along * t;
        if (p.y > 2.3 && along.y > 0.0) {
            return MISSED; // over the top, and climbing
        }
        float d = stones(p);
        if (d < -0.02) {
            return t; // inside a stone: a step was too long
        }
        if (d < 0.0006 * t + 0.0004) {
            return t;
        }
        t += 0.8 * d;
        if (t > 30.0) {
            return MISSED;
        }
    }
    return GAVE_UP;
}

vec3 sky(vec3 along) {
    float up = max(along.y, 0.0);
    vec3 c = mix(vec3(0.98, 0.52, 0.26), vec3(0.13, 0.20, 0.42), pow(up, 0.45));
    float sun = max(dot(along, SUN), 0.0);
    return c + vec3(1.0, 0.55, 0.25) * (0.35 * pow(sun, 12.0) + 3.0 * pow(sun, 900.0));
}

float slope(vec3 p, vec3 e) {
    return stones(p + e) - stones(p - e);
}

vec3 stone(vec3 p, vec3 along) {
    vec2 e = vec2(0.002, 0.0);
    vec3 n = normalize(vec3(slope(p, e.xyy), slope(p, e.yxy), slope(p, e.yyx)));
    vec3 light = vec3(0.10, 0.13, 0.22) * (0.7 + 0.5 * n.y);
    float facing = dot(n, SUN);
    if (facing > 0.0) {
        // turned to the sun, so ask whether another stone is in the way
        if (walk(p + n * 0.01, SUN) == MISSED) {
            light += vec3(1.5, 0.82, 0.42) * facing;
        }
    }
    return light * vec3(0.72, 0.68, 0.62);
}

void main() {
    vec2 s = (uv * 2.0 - 1.0) * vec2(pc.aspect, 1.0);
    vec3 eye = vec3(cos(pc.angle) * 8.2, 1.35, sin(pc.angle) * 8.2);
    vec3 ahead = normalize(vec3(0.0, 0.75, 0.0) - eye);
    vec3 side = normalize(cross(ahead, vec3(0.0, 1.0, 0.0)));
    vec3 along = normalize(ahead * 2.1 + side * s.x + cross(side, ahead) * s.y);

    float water = along.y < 0.0 ? -eye.y / along.y : 1e9;
    float t = walk(eye, along);
    vec3 c;
    if (t > 0.0 && t < water) {
        c = stone(eye + along * t, along);
    }
    else if (water < 1e9) {
        vec3 p = eye + along * water;
        float ripple = 0.012 / (1.0 + 0.003 * water * water); // smaller than a pixel in the distance
        vec3 n = normalize(vec3(ripple * sin(p.x * 9.0 + p.z * 4.0), 1.0, ripple * sin(p.z * 11.0 - p.x * 3.0)));
        vec3 bounced = reflect(along, n);
        float again = walk(p, bounced);
        vec3 seen = again > 0.0 ? stone(p + bounced * again, bounced) : sky(bounced);
        float mirror = 0.12 + 0.88 * pow(1.0 - max(-dot(along, n), 0.0), 4.0);
        c = mix(vec3(0.02, 0.05, 0.07), seen, mirror);
    }
    else {
        c = sky(along);
    }
    color = vec4(c / (1.0 + 0.35 * c), 1.0);
}

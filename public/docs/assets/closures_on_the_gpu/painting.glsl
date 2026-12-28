#ifndef CLOSURES_painting
#define CLOSURES_painting
layout(std430, set = 0, binding = 56) readonly buffer closures_painting { float k[]; } painting_records;
float painting_k(int at) { return painting_records.k[at]; }
float painting_head(int i, int n) { return painting_k(1 + i * 10 + n); }
int painting_count() { return int(painting_k(0)); }
float painting_opacity(int i) { return painting_head(i, 4); }
float painting_shape0(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    float v1 = painting_k(o + 2) * v0.x;
    float v2 = painting_k(o + 3) * v0.y;
    float v3 = v1 - v2;
    float v4 = painting_k(o + 3) * v0.x;
    float v5 = painting_k(o + 2) * v0.y;
    float v6 = v4 + v5;
    vec2 v7 = vec2(v3, v6);
    float v8 = abs(v7.x);
    float v9 = v8 - painting_k(o + 4);
    float v10 = max(v9, painting_k(o + 5));
    float v11 = painting_k(o + 6) * v7.x;
    float v12 = v11 * v7.x;
    float v13 = v7.y + v12;
    vec2 v14 = vec2(v10, v13);
    float v15 = length(v14);
    float v16 = v15 - painting_k(o + 7);
    return v16;
}
float painting_shape1(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    float v1 = painting_k(o + 2) * v0.x;
    float v2 = painting_k(o + 3) * v0.y;
    float v3 = v1 - v2;
    float v4 = painting_k(o + 3) * v0.x;
    float v5 = painting_k(o + 2) * v0.y;
    float v6 = v4 + v5;
    vec2 v7 = vec2(v3, v6);
    float v8 = abs(v7.x);
    float v9 = v8 - painting_k(o + 4);
    float v10 = max(v9, painting_k(o + 5));
    vec2 v11 = vec2(v10, v7.y);
    float v12 = length(v11);
    float v13 = v12 - painting_k(o + 6);
    return v13;
}
float painting_shape2(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    float v1 = v0.y / painting_k(o + 2);
    float v2 = clamp(v1, painting_k(o + 3), painting_k(o + 4));
    float v3 = v2 * v2;
    float v4 = v3 * painting_k(o + 5);
    float v5 = v0.x - v4;
    float v6 = v2 * painting_k(o + 6);
    float v7 = v0.y - v6;
    vec2 v8 = vec2(v5, v7);
    float v9 = length(v8);
    float v10 = painting_k(o + 7) - v2;
    float v11 = v10 * painting_k(o + 8);
    float v12 = v9 - v11;
    return v12;
}
float painting_shape3(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    vec2 v1 = v0 * vec2(painting_k(o + 2), painting_k(o + 3));
    float v2 = length(v1);
    float v3 = v2 - painting_k(o + 4);
    return v3;
}
float painting_shape(int i, vec2 p) {
    int o = int(painting_head(i, 1));
    switch (int(painting_head(i, 0))) {
        case 0: return painting_shape0(p, o);
        case 1: return painting_shape1(p, o);
        case 2: return painting_shape2(p, o);
        case 3: return painting_shape3(p, o);
        default: return 1.0E18;
    }
}
vec3 painting_shade0(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    float v1 = painting_k(o + 2) * v0.x;
    float v2 = painting_k(o + 3) * v0.y;
    float v3 = v1 - v2;
    float v4 = painting_k(o + 3) * v0.x;
    float v5 = painting_k(o + 2) * v0.y;
    float v6 = v4 + v5;
    vec2 v7 = vec2(v3, v6);
    float v8 = v7.y * painting_k(o + 4);
    float v9 = v8 + painting_k(o + 5);
    float v10 = sin(v9);
    float v11 = v7.y * painting_k(o + 6);
    float v12 = v7.x * painting_k(o + 7);
    float v13 = v11 + v12;
    float v14 = v13 + painting_k(o + 8);
    float v15 = sin(v14);
    float v16 = v10 * v15;
    float v17 = painting_k(o + 9) * v16;
    float v18 = painting_k(o + 10) + v17;
    float v19 = v7.y * painting_k(o + 11);
    float v20 = v18 + v19;
    vec3 v21 = vec3(painting_k(o + 12), painting_k(o + 13), painting_k(o + 14)) * v20;
    return v21;
}
vec3 painting_shade1(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    float v1 = painting_k(o + 2) * v0.x;
    float v2 = painting_k(o + 3) * v0.y;
    float v3 = v1 - v2;
    float v4 = painting_k(o + 3) * v0.x;
    float v5 = painting_k(o + 2) * v0.y;
    float v6 = v4 + v5;
    vec2 v7 = vec2(v3, v6);
    float v8 = v7.y * painting_k(o + 4);
    float v9 = v8 + painting_k(o + 5);
    float v10 = sin(v9);
    float v11 = painting_k(o + 6) * v10;
    float v12 = painting_k(o + 7) + v11;
    float v13 = v7.y * painting_k(o + 8);
    float v14 = v12 + v13;
    vec3 v15 = vec3(painting_k(o + 9), painting_k(o + 10), painting_k(o + 11)) * v14;
    return v15;
}
vec3 painting_shade2(vec2 p, int o) {
    float v0 = p.y - painting_k(o + 0);
    float v1 = v0 / painting_k(o + 1);
    float v2 = clamp(v1, painting_k(o + 2), painting_k(o + 3));
    float v3 = p.x - painting_k(o + 4);
    float v4 = v2 * v2;
    float v5 = v4 * painting_k(o + 5);
    float v6 = v3 - v5;
    float v7 = v6 / painting_k(o + 6);
    vec3 v8 = mix(vec3(painting_k(o + 7), painting_k(o + 8), painting_k(o + 9)), vec3(painting_k(o + 10), painting_k(o + 11), painting_k(o + 12)), v2);
    float v9 = v7 * painting_k(o + 13);
    float v10 = painting_k(o + 14) + v9;
    float v11 = v7 * painting_k(o + 15);
    float v12 = sin(v11);
    float v13 = painting_k(o + 16) * v12;
    float v14 = v10 + v13;
    vec3 v15 = v8 * v14;
    return v15;
}
vec3 painting_shade3(vec2 p, int o) {
    vec2 v0 = p - vec2(painting_k(o + 0), painting_k(o + 1));
    float v1 = length(v0);
    float v2 = v1 / painting_k(o + 2);
    float v3 = smoothstep(painting_k(o + 3), painting_k(o + 4), v2);
    float v4 = painting_k(o + 5) * v3;
    float v5 = painting_k(o + 6) + v4;
    float v6 = p.y - painting_k(o + 7);
    float v7 = painting_k(o + 8) * v6;
    float v8 = v5 + v7;
    vec3 v9 = vec3(painting_k(o + 9), painting_k(o + 10), painting_k(o + 11)) * v8;
    return v9;
}
vec3 painting_shade(int i, vec2 p) {
    int o = int(painting_head(i, 3));
    switch (int(painting_head(i, 2))) {
        case 0: return painting_shade0(p, o);
        case 1: return painting_shade1(p, o);
        case 2: return painting_shade2(p, o);
        case 3: return painting_shade3(p, o);
        default: return vec3(0.0);
    }
}
float painting_ball(int i, vec2 p) {
    float r = painting_head(i, 9);
    return r < 0.0 ? -1.0E18 : length(p - vec2(painting_head(i, 6), painting_head(i, 7))) - r;
}
int painting_place(int n) { return int(painting_k(1 + painting_count() * 10 + n)); }
float painting_best = 0.0;
int painting_found = -1;
void painting_try(int i, vec2 p) {
    if (painting_ball(i, p) > painting_best) return;
    float d = painting_shape(i, p) * painting_head(i, 5);
    if (d < painting_best || (d == painting_best && i < painting_found)) { painting_best = d; painting_found = i; }
}
float painting_box(int at, vec2 p) {
    vec2 q = abs(p - vec2(painting_k(at + 0), painting_k(at + 1))) - vec2(painting_k(at + 2), painting_k(at + 3));
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0);
}
float painting_nearest(vec2 p, out int which) {
    int recent = painting_found;
    painting_best = 1.0E18;
    painting_found = -1;
    for (int e = painting_place(0); painting_k(e) < 16777216.0; e++) painting_try(int(painting_k(e)), p);
    if (recent >= 0) painting_try(recent, p); // a ray's next step is likely to be near the same drawing
    int leaves = painting_place(1), nodes = painting_place(2), count = painting_place(3), n = 0;
    for (int step = 0; step < count && n < count; step++) {
        int at = nodes + n * 6;
        if (painting_box(at, p) > painting_best) { n = int(painting_k(at + 4)); continue; }
        int leaf = int(painting_k(at + 5));
        if (leaf >= 0) for (int j = 0; j < leaf % 8; j++) painting_try(int(painting_k(leaves + leaf / 8 + j)), p);
        n++;
    }
    which = painting_found;
    return painting_best;
}
int painting_next(vec2 p, float margin, inout ivec2 at) {
    for (int step = 0; step <= painting_count(); step++) {
        int near = int(painting_k(at.x)), i = min(near, int(painting_k(at.y)));
        if (i >= 16777216.0) break;
        if (i == near) at.x++; else at.y++;
        if (painting_ball(i, p) <= margin) return i;
    }
    return -1;
}
int painting_previous(vec2 p, float margin, inout ivec2 at) {
    for (int step = 0; step <= painting_count(); step++) {
        int near = int(painting_k(at.x)), i = max(near, int(painting_k(at.y)));
        if (i < 0) break;
        if (i == near) at.x--; else at.y--;
        if (painting_ball(i, p) <= margin) return i;
    }
    return -1;
}
ivec2 painting_lists(vec2 p, float margin) {
    ivec2 at = ivec2(painting_place(4), painting_place(0));
    vec2 q = p - vec2(painting_k(1 + painting_count() * 10 + 5), painting_k(1 + painting_count() * 10 + 6));
    int level = painting_place(8), levels = painting_place(7);
    for (int l = 0; l < levels; l++) {
        float wide = painting_k(level + 4 * l);
        if (margin > wide * 0.5) continue;
        ivec2 size = ivec2(int(painting_k(level + 4 * l + 1)), int(painting_k(level + 4 * l + 2)));
        ivec2 c = clamp(ivec2(floor(q / wide)), ivec2(0), size - 1);
        at.x = int(painting_k(int(painting_k(level + 4 * l + 3)) + c.y * size.x + c.x));
        break;
    }
    return at;
}
int painting_first(vec2 p, float margin, out ivec2 at) {
    at = painting_lists(p, margin);
    return painting_next(p, margin, at);
}
int painting_last(vec2 p, float margin, out ivec2 at) {
    at = painting_lists(p, margin);
    at -= ivec2(int(painting_k(at.x - 1)), int(painting_k(at.y - 1))) + 2;
    return painting_previous(p, margin, at);
}
const int painting_room = 32;
int painting_along(vec2 from, vec2 ray, float margin, out int found[32]) {
    int n = 0;
    for (int e = painting_place(0); painting_k(e) < 16777216.0; e++) {
        if (n < 32) found[n] = int(painting_k(e));
        n++;
    }
    int leaves = painting_place(1), nodes = painting_place(2), count = painting_place(3), m = 0;
    for (int step = 0; step < count && m < count; step++) {
        int at = nodes + m * 6;
        vec2 b = vec2(painting_k(at + 0), painting_k(at + 1)) - from;
        if (length(b - ray * max(dot(b, ray), 0.0)) > length(vec2(painting_k(at + 2), painting_k(at + 3))) + margin) { m = int(painting_k(at + 4)); continue; }
        int leaf = int(painting_k(at + 5));
        if (leaf >= 0) for (int j = 0; j < leaf % 8; j++) {
            int i = int(painting_k(leaves + leaf / 8 + j));
            vec2 c = vec2(painting_head(i, 6), painting_head(i, 7)) - from;
            if (length(c - ray * max(dot(c, ray), 0.0)) >= painting_head(i, 9) + margin) continue;
            if (n < 32) found[n] = i;
            n++;
        }
        m++;
    }
    return n;
}
float painting_nearest(vec2 p, int found[32], int count, out int which) {
    if (count > 32) return painting_nearest(p, which);
    painting_best = 1.0E18;
    painting_found = -1;
    for (int j = 0; j < count; j++) painting_try(found[j], p);
    which = painting_found;
    return painting_best;
}
#endif

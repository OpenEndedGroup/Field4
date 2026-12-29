#version 450
layout(local_size_x = 64) in;

void main() {
    uint n = gl_GlobalInvocationID.x + 1u;
    while (n != 1u) {
        if (n % 2u == 0u) {
            n = n / 2u;
        }
        else {
            n = 3u * n + 1u;
        }
    }
}

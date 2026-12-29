#version 150

// The whole frame's range from the 16x16 grid: r = coldest, g = hottest.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;

out vec4 fragColor;

void main() {
    float lo = 1.0;
    float hi = 0.0;
    for (int x = 0; x < 16; x++) {
        for (int y = 0; y < 16; y++) {
            vec2 range = texture(DiffuseSampler, (vec2(x, y) + 0.5) / 16.0).rg;
            lo = min(lo, range.r);
            hi = max(hi, range.g);
        }
    }
    fragColor = vec4(lo, hi, 0.0, 1.0);
}

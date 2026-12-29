#version 150

// Coldest and hottest brightness over one cell of a 16x16 grid of the scene: r = min, g = max.

uniform sampler2D DiffuseSampler;

in vec2 texCoord;

out vec4 fragColor;

const float GRID = 16.0;
const int SAMPLES = 8;

void main() {
    vec2 cell = floor(texCoord * GRID) / GRID;
    float lo = 1.0;
    float hi = 0.0;
    for (int x = 0; x < SAMPLES; x++) {
        for (int y = 0; y < SAMPLES; y++) {
            vec2 uv = cell + (vec2(x, y) + 0.5) / (float(SAMPLES) * GRID);
            float l = dot(texture(DiffuseSampler, uv).rgb, vec3(0.2126, 0.7152, 0.0722));
            lo = min(lo, l);
            hi = max(hi, l);
        }
    }
    fragColor = vec4(lo, hi, 0.0, 1.0);
}

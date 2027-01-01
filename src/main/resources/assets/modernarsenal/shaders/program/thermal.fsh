#version 150

// The scene comes in with the thermal lightmap: the world dim, block light warm, living things white, the sky black.
// Its brightness is the heat, stretched over the frame's own range (the sensor's auto gain); the palette colours it.

uniform sampler2D DiffuseSampler;
uniform sampler2D GainSampler;
uniform float Time;
uniform float Palette;
uniform float Rows;
/** A sight file's own colours from cold to hot, each 0xRRGGBB; with no Stops the Palette is used. */
uniform float Stops;
uniform float Stop0;
uniform float Stop1;
uniform float Stop2;
uniform float Stop3;
uniform float Stop4;
uniform float Stop5;
uniform float Stop6;
uniform float Stop7;
/** The sensor's noise, 0 to 1: grain on every screen pixel and flicker along the lines, new each frame. */
uniform float Noise;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

/** The gain never stretches less than this much heat over the full scale, so a flat scene stays calm. */
const float MIN_SPAN = 0.25;
/** A real white-hot picture is never black: the coldest is a dark grey, and the mid tones sit higher. */
const float WHITE_FLOOR = 0.16;
const float WHITE_GAMMA = 0.8;

float heatAt(vec2 uv) {
    return dot(texture(DiffuseSampler, uv).rgb, vec3(0.2126, 0.7152, 0.0722));
}

vec3 ironbow(float t) {
    vec3 c = mix(vec3(0.0, 0.0, 0.05), vec3(0.35, 0.0, 0.55), smoothstep(0.0, 0.3, t));
    c = mix(c, vec3(0.85, 0.1, 0.2), smoothstep(0.25, 0.55, t));
    c = mix(c, vec3(1.0, 0.6, 0.0), smoothstep(0.5, 0.8, t));
    return mix(c, vec3(1.0, 1.0, 0.85), smoothstep(0.8, 1.0, t));
}

vec3 unpack(float c) {
    return vec3(floor(c / 65536.0), floor(mod(c / 256.0, 256.0)), mod(c, 256.0)) / 255.0;
}

vec3 gradient(float t) {
    float stops[8] = float[8](Stop0, Stop1, Stop2, Stop3, Stop4, Stop5, Stop6, Stop7);
    float at = t * (Stops - 1.0);
    int low = int(min(at, Stops - 2.0));
    return mix(unpack(stops[low]), unpack(stops[low + 1]), at - float(low));
}

// red monochrome: the scene drowned in dark red, only the hottest stands out, turning yellow
vec3 ember(float t) {
    vec3 c = mix(vec3(0.03, 0.0, 0.0), vec3(0.3, 0.01, 0.0), smoothstep(0.0, 0.45, t));
    c = mix(c, vec3(0.8, 0.07, 0.02), smoothstep(0.45, 0.8, t));
    return mix(c, vec3(1.0, 0.86, 0.35), smoothstep(0.8, 1.0, t));
}

// 1st/2nd generation: a scanning sensor on a green phosphor screen, its lines visible
vec3 phosphor(float t) {
    float line = 0.82 + 0.18 * step(1.0, mod(floor(texCoord.y / oneTexel.y), 3.0));
    vec2 d = texCoord - 0.5;
    float vignette = 1.0 - 0.6 * dot(d, d);
    return vec3(0.12, 1.0, 0.3) * (0.06 + 0.94 * pow(t, 0.9)) * line * vignette;
}

float noise(vec2 p) {
    return fract(sin(dot(p + fract(Time * 7.0), vec2(12.9898, 78.233))) * 43758.5453);
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(127.1, 311.7))) * 43758.5453);
}

/** An early imager's noise: fine grain that boils frame to frame, and whole lines a little brighter or darker. */
float sensorNoise() {
    vec2 px = floor(texCoord / oneTexel);
    float frame = floor(Time * 60.0);
    float grain = hash(px + vec2(frame * 1.31, frame * 2.17)) + hash(px.yx + vec2(frame * 0.73, 7.0)) - 1.0;
    float line = hash(vec2(px.y, frame)) - 0.5;
    return Noise * (0.5 * grain + 0.2 * line);
}

void main() {
    // one sensor pixel, a little soft: its centre and four neighbours
    // the sensor's square pixels, Rows of them over the screen height (the module's setting)
    vec2 cell = vec2(oneTexel.x / oneTexel.y, 1.0) / max(Rows, 1.0);
    vec2 pixel = floor(texCoord / cell);
    vec2 uv = (pixel + 0.5) * cell;
    float heat = heatAt(uv) * 0.6
            + (heatAt(uv + vec2(cell.x, 0.0)) + heatAt(uv - vec2(cell.x, 0.0))
            + heatAt(uv + vec2(0.0, cell.y)) + heatAt(uv - vec2(0.0, cell.y))) * 0.1;
    vec2 range = texture(GainSampler, vec2(0.5)).rg;
    float lo = range.r;
    float hi = max(range.g, lo + MIN_SPAN);
    float t = clamp((heat - lo) / (hi - lo), 0.0, 1.0);
    t = clamp(t + (noise(pixel) - 0.5) * 0.05 + sensorNoise(), 0.0, 1.0);

    vec3 color = Stops > 1.5 ? gradient(t) : Palette < 0.5 ? vec3(WHITE_FLOOR + (1.0 - WHITE_FLOOR) * pow(t, WHITE_GAMMA))
            : Palette < 1.5 ? ironbow(t) : Palette < 2.5 ? phosphor(t) : ember(t);
    fragColor = vec4(color, 1.0);
}

#version 150

// A day channel as its sight file tones it: colour drained, darks lifted, a tint, grain and darker corners.
// "tv" is the washed black and white camera.

uniform sampler2D DiffuseSampler;
uniform float Time;
uniform float Saturation;
uniform float Lift;
uniform float Gain;
/** 0xRRGGBB. */
uniform float Tint;
uniform float Grain;
uniform float Vignette;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

vec3 unpack(float c) {
    return vec3(floor(c / 65536.0), floor(mod(c / 256.0, 256.0)), mod(c, 256.0)) / 255.0;
}

float noise(vec2 p) {
    return fract(sin(dot(p + fract(Time * 7.0), vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    vec3 scene = texture(DiffuseSampler, texCoord).rgb;
    float lum = dot(scene, vec3(0.2126, 0.7152, 0.0722));
    vec2 d = texCoord - 0.5;
    vec3 v = (Lift + Gain * mix(vec3(lum), scene, Saturation)) * unpack(Tint);
    v = v * (1.0 - Vignette * dot(d, d)) + (noise(floor(texCoord / oneTexel)) - 0.5) * Grain;
    fragColor = vec4(clamp(v, 0.0, 1.0), 1.0);
}

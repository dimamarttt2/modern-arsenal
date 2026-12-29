#version 150

// A day TV channel: a black and white camera whose picture is washed out, the darks lifted to grey,
// a little grain and darker corners.

uniform sampler2D DiffuseSampler;
uniform float Time;

in vec2 texCoord;
in vec2 oneTexel;

out vec4 fragColor;

/** From MTC screenshots: dark ground 10 % → 38 %, sky 53 % → 75 %. */
const float LIFT = 0.30;
const float GAIN = 0.80;

float noise(vec2 p) {
    return fract(sin(dot(p + fract(Time * 7.0), vec2(12.9898, 78.233))) * 43758.5453);
}

void main() {
    float lum = dot(texture(DiffuseSampler, texCoord).rgb, vec3(0.2126, 0.7152, 0.0722));
    vec2 d = texCoord - 0.5;
    float v = (LIFT + GAIN * lum) * (1.0 - 0.35 * dot(d, d)) + (noise(floor(texCoord / oneTexel)) - 0.5) * 0.03;
    fragColor = vec4(vec3(clamp(v, 0.0, 1.0)), 1.0);
}

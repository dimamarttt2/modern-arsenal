#version 150

// The heat of the body: its own warmth all over, and up to four hot spots (view-space centre, radius) fading smoothly
// over the real surface. White, added on top of the frame.

uniform sampler2D Sampler0;
uniform vec4 FogColor;
uniform float Heat;
uniform mat4 Spots;
uniform vec4 SpotHeat;

in vec2 texCoord0;
in vec3 viewPos;

out vec4 fragColor;

void main() {
    if (texture(Sampler0, texCoord0).a < 0.1) discard;
    float heat = Heat;
    for (int i = 0; i < 4; i++) {
        vec4 spot = Spots[i];
        heat += SpotHeat[i] * (1.0 - smoothstep(0.0, spot.w, distance(viewPos, spot.xyz)));
    }
    // FogColor is not used for colour, but Sable sets it on every shader it draws bodies with
    fragColor = vec4(1.0, 1.0, 1.0, min(heat, 1.0) * step(-1.0, FogColor.a));
}

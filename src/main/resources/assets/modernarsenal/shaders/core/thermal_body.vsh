#version 150

// A Sable body drawn once more for the thermal imager: its own geometry, in view space for the hot spots.

in vec3 Position;
in vec4 Color;
in vec2 UV0;
in ivec2 UV2;
in vec3 Normal;

uniform mat4 ModelViewMat;
uniform mat4 ProjMat;
uniform vec3 ChunkOffset;

out vec2 texCoord0;
out vec3 viewPos;

void main() {
    vec4 view = ModelViewMat * vec4(Position + ChunkOffset, 1.0);
    viewPos = view.xyz;
    gl_Position = ProjMat * view;
    texCoord0 = UV0;
}

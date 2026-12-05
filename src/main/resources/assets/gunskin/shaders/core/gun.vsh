#version 450
layout(std140) uniform GunInfo {
    vec4 Proj; // x y 投影系数, z 亮度
};
layout(location = 0) in vec3 Position;
layout(location = 1) in vec2 UV0;
layout(location = 0) out vec2 texCoord;
layout(location = 1) out vec3 viewPos;
void main() {
    texCoord = UV0;
    viewPos = Position;
    gl_Position = vec4(Position.x * Proj.x, Position.y * Proj.y, 0.02, -Position.z);
}

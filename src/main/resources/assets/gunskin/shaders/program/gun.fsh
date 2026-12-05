#version 450
uniform sampler2D Tex;
layout(std140) uniform GunInfo {
    vec4 Proj;
};
layout(location = 0) in vec2 texCoord;
layout(location = 1) in vec3 viewPos;
layout(location = 0) out vec4 fragColor;
void main() {
    vec4 color = texture(Tex, texCoord);
    if (color.a < 0.1) discard;
    vec3 n = normalize(cross(dFdx(viewPos), dFdy(viewPos)));
    float shade = 0.65 + 0.35 * abs(dot(n, normalize(vec3(0.3, 0.8, 0.5))));
    fragColor = vec4(color.rgb * shade * Proj.z, 1.0);
}

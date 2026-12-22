#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// How near it is (0.05 / blocks, 0 for the sky), in 24 bits. The depth runs from 1 (near) to 0 here.
void main() {
    float n = floor(texture(InSampler, texCoord).r * 16777215.0 + 0.5);
    float hi = floor(n / 65536.0);
    float mid = floor((n - hi * 65536.0) / 256.0);
    fragColor = vec4(hi, mid, n - hi * 65536.0 - mid * 256.0, 255.0) / 255.0;
}

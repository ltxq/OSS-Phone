#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(location = 0) out vec4 fragColor;

// The middle of a wider picture, as high as it is: how wide this one is follows from how fast texCoord runs.
void main() {
    vec2 from = vec2(textureSize(InSampler, 0));
    float wide = abs(dFdy(texCoord.y)) / abs(dFdx(texCoord.x));
    float part = min(1.0, wide * from.y / from.x);
    fragColor = vec4(texture(InSampler, vec2(0.5 + (texCoord.x - 0.5) * part, texCoord.y)).rgb, 1.0);
}

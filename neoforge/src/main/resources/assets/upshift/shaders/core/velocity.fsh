#version 450
uniform sampler2D DepthSampler;
uniform sampler2D CurrentSampler;
uniform sampler2D PreviousSampler;
layout(std140) uniform VelocityParams {
    mat4 ToPrevious;
    vec4 Params; // history available, jitter UV, reserved
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

float errorAt(vec2 uv, vec3 reference) {
    vec3 d = textureLod(PreviousSampler, uv, 0.0).rgb - reference;
    return dot(d, d);
}

void main() {
    vec2 uv = texCoord;
    vec2 sampleUv = uv + Params.yz;
    float depth = texture(DepthSampler, sampleUv).r;
    vec4 clip = ToPrevious * vec4(uv.x * 2.0 - 1.0, 1.0 - uv.y * 2.0, depth, 1.0);
    // Negative alpha invalidates history, B stores the current reversed depth.
    fragColor = vec4(0.0, 0.0, depth, -1.0);
    if (clip.w <= 1e-6 || any(isnan(clip)) || any(isinf(clip))) return;
    vec2 prev = clip.xy / clip.w * vec2(0.5, -0.5) + 0.5;
    if (any(greaterThan(abs(prev - 0.5), vec2(0.5)))) return;
    vec3 reference = texture(CurrentSampler, sampleUv).rgb;
    // Refine camera motion with a coarse-to-fine local search on moving edges.
    float cost = errorAt(prev, reference);
    if (Params.x > 0.5 && cost > 0.012 && depth > 0.0) {
        vec2 pixel = 1.0 / vec2(textureSize(CurrentSampler, 0));
        vec2 axis = vec2(pixel.x, pixel.y);
        vec3 a = textureLod(CurrentSampler, sampleUv - axis, 0.0).rgb;
        vec3 b = textureLod(CurrentSampler, sampleUv + axis, 0.0).rgb;
        cost += 0.5 * (errorAt(prev - axis, a) + errorAt(prev + axis, b));
        for (int stepSize = 4; stepSize >= 1; stepSize /= 2) {
            vec2 center = prev;
            for (int i = 0; i < 4; i++) {
                vec2 dir = i < 2 ? vec2(1,0) : vec2(0,1);
                vec2 q = center + dir * pixel * float((i % 2 == 0 ? 1 : -1) * stepSize);
                float e = errorAt(q, reference) + 0.5 * (errorAt(q - axis, a) + errorAt(q + axis, b));
                if (e + 0.002 < cost) { cost = e; prev = q; }
            }
        }
        if (cost > 0.12) return;
    }
    fragColor = vec4(prev - uv, depth, clamp(clip.z / clip.w, 0.0, 1.0));
}

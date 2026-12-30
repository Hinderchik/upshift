#version 450
uniform sampler2D ColorSampler;
uniform sampler2D HistorySampler;
uniform sampler2D MotionSampler;
layout(std140) uniform TaauParams {
    vec4 Params; // current weight, history valid, projection jitter UV
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

void main() {
    vec2 uv = texCoord + Params.zw;
    vec4 motion = texture(MotionSampler, texCoord);
    vec3 current = texture(ColorSampler, uv).rgb;
    fragColor = vec4(current, motion.b);
    vec2 prev = texCoord + motion.xy;
    if (Params.y < 0.5 || motion.a < 0.0 || any(greaterThan(abs(prev - 0.5), vec2(0.5)))) return;
    vec4 old = textureLod(HistorySampler, prev, 0.0);
    if (abs(old.a - motion.a) > max(0.00001, motion.a * 0.04)) return;
    vec2 pixel = 1.0 / vec2(textureSize(ColorSampler, 0));
    vec3 lo = current, hi = current;
    for (int i = 0; i < 4; i++) {
        vec2 d = i < 2 ? vec2(pixel.x, 0) : vec2(0, pixel.y);
        vec3 c = textureLod(ColorSampler, uv + (i % 2 == 0 ? d : -d), 0.0).rgb;
        lo = min(lo, c);
        hi = max(hi, c);
    }
    vec3 history = clamp(old.rgb, lo, hi);
    float weight = mix(Params.x, 1.0, smoothstep(0.08, 0.4, length(current - history)));
    fragColor.rgb = mix(history, current, weight);
}

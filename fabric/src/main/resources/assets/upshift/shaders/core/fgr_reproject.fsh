#version 450
uniform sampler2D InSampler;
uniform sampler2D GuiSampler;
uniform sampler2D WorldSampler;
uniform sampler2D MotionSampler;
layout(std140) uniform WarpParams {
    mat4 InvWarp;
    vec4 Params; // motion available, interpolation fraction
};
layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

bool visible(vec2 uv) { return all(lessThanEqual(abs(uv - 0.5), vec2(0.5))); }

void main() {
    vec3 real = texture(GuiSampler, texCoord).rgb;
    vec3 world = texture(WorldSampler, texCoord).rgb;
    // Keep pixels changed by hands, post effects or GUI in final screen coordinates.
    vec3 delta = abs(real - world);
    fragColor = vec4(real, 1.0);
    if (max(delta.r, max(delta.g, delta.b)) > 0.5 / 255.0) return;

    float t = Params.y;
    if (Params.x < 0.5) {
        vec4 p = InvWarp * vec4(texCoord * vec2(2,-2) + vec2(-1,1), 0.0, 1.0);
        if (p.w <= 1e-6) return;
        vec2 uv = p.xy / p.w * vec2(0.5,-0.5) + 0.5;
        if (visible(uv)) fragColor.rgb = textureLod(InSampler, uv, 0.0).rgb;
        return;
    }
    // Backward field lives in current-frame coordinates. Invert once at the
    // requested time before sampling both endpoints along the same trajectory.
    vec4 motion = textureLod(MotionSampler, texCoord, 0.0);
    if (motion.a < 0.0) return;
    vec2 now = texCoord - (1.0 - t) * motion.xy;
    if (!visible(now)) return;
    vec4 refined = textureLod(MotionSampler, now, 0.0);
    if (refined.a < 0.0) return;
    now = texCoord - (1.0 - t) * refined.xy;
    vec2 old = texCoord + t * refined.xy;
    if (!visible(now)) return;
    vec3 current = textureLod(WorldSampler, now, 0.0).rgb;
    fragColor.rgb = current;
    if (!visible(old) || abs(motion.b - refined.b) > max(1e-5, refined.b * 0.05)) return;
    vec3 previous = textureLod(InSampler, old, 0.0).rgb;
    float reject = smoothstep(0.06, 0.25, length(previous - current));
    fragColor.rgb = mix(previous, current, mix(t, 1.0, reject));
}

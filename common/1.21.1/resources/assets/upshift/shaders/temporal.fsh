#version 150
in vec2 uv;
out vec4 fragColor;
uniform sampler2D InSampler, Depth, History, OldDepth;
uniform mat4 Warp;
uniform vec2 Jitter;
uniform float Weight;
void main(){
    vec2 sampleUV = uv + Jitter;
    vec3 current = texture(InSampler, sampleUV).rgb;
    float z = texture(Depth, sampleUV).r;
    gl_FragDepth = z;
    fragColor = vec4(current, 1.0);
    if (Weight >= 1.0 || z >= 1.0) return;
    vec4 clip = Warp * vec4(uv * 2.0 - 1.0, z * 2.0 - 1.0, 1.0);
    if (clip.w <= 0.00001) return;
    vec3 prev = clip.xyz / clip.w * 0.5 + 0.5;
    if (any(greaterThan(abs(prev - 0.5), vec3(0.5)))) return;
    float oldZ = texture(OldDepth, prev.xy).r;
    if (abs(prev.z - oldZ) > max(0.00001, (1.0 - prev.z) * 0.035)) return;
    vec3 lo = current, hi = current;
    vec2 px = 1.0 / vec2(textureSize(InSampler,0));
    for (int i=0;i<4;i++) {
        vec2 stepUV = i<2 ? vec2(px.x,0) : vec2(0,px.y);
        vec3 c = texture(InSampler, sampleUV + (i%2 == 0 ? stepUV : -stepUV)).rgb;
        lo = min(lo,c); hi = max(hi,c);
    }
    vec3 old = clamp(texture(History, prev.xy).rgb, lo, hi);
    float reject = smoothstep(0.08,0.38,length(old-current));
    fragColor = vec4(mix(old,current,mix(Weight,1.0,reject)),1.0);
}

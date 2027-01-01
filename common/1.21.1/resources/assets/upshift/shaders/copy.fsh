#version 150
in vec2 uv;
out vec4 fragColor;
uniform sampler2D InSampler, Depth;
void main(){
    fragColor = vec4(texture(InSampler,uv).rgb,1);
    gl_FragDepth = texture(Depth,uv).r;
}

#version 150
uniform sampler2D Depth;
uniform mat4 Warp;
uniform vec2 Jitter;
in vec2 uv;
out vec4 fragColor;
void main(){
    float z=texture(Depth,uv).r;
    vec2 p=uv-Jitter;
    vec4 prev=Warp*vec4(p*2.-1.,z*2.-1.,1.);
    vec2 offset=prev.xy/max(prev.w,.00001)*.5+.5-p;
    fragColor=vec4(offset,z,prev.w>0. && z<1.?1.:-1.);
}

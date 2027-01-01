package dev.upshift.legacy;

import com.mojang.blaze3d.pipeline.RenderTarget;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import static org.lwjgl.opengl.GL32C.*;

/** GL 3.2 core passes for the 1.21.1 renderer only. All calls run on the render thread. */
final class Effects {
    private final HashMap<String,Integer> programs = new HashMap<>();
    private final int[] bound = new int[4];
    private int vao, program;
    private static int compile(String file, int type) {
        try (var stream = Effects.class.getResourceAsStream("/assets/upshift/shaders/"+file)) {
            if (stream == null) throw new IllegalStateException(file);
            String source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            int shader = glCreateShader(type);
            glShaderSource(shader, source);
            glCompileShader(shader);
            if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) {
                String log = glGetShaderInfoLog(shader);
                glDeleteShader(shader);
                throw new IllegalStateException(file+" "+log);
            }
            return shader;
        } catch (IOException e) { throw new IllegalStateException(file,e); }
    }

    private static int link(String fragment) {
        int vert = compile("fullscreen.vsh",GL_VERTEX_SHADER);
        int frag = 0;
        try {
            frag = compile(fragment+".fsh",GL_FRAGMENT_SHADER);
            int id = glCreateProgram();
            glAttachShader(id,vert);
            glAttachShader(id,frag);
            glBindFragDataLocation(id,0,"fragColor");
            glLinkProgram(id);
            if (glGetProgrami(id,GL_LINK_STATUS)==0) {
                String log=glGetProgramInfoLog(id);
                glDeleteProgram(id);
                throw new IllegalStateException(log);
            }
            return id;
        } finally {
            glDeleteShader(vert);
            if (frag!=0) glDeleteShader(frag);
        }
    }

    private int area, search, nisBuffer;
    private static byte[] data(String file){
        try(var stream=Effects.class.getResourceAsStream("/assets/upshift/"+file+".bin")){
            if(stream==null) throw new IllegalStateException(file);
            return stream.readAllBytes();
        }catch(IOException e){ throw new IllegalStateException(e); }
    }

    private static int table(String name,int w,int h,int format,int channels){
        int tex=glGenTextures();
        int old=glGetInteger(GL_TEXTURE_BINDING_2D);
        var bytes=org.lwjgl.system.MemoryUtil.memAlloc(w*h*channels);
        try {
            glBindTexture(GL_TEXTURE_2D,tex);
            glTexImage2D(GL_TEXTURE_2D,0,format,w,h,0,channels==1?GL_RED:GL_RG,GL_UNSIGNED_BYTE,
                bytes.put(data("smaa/"+name)).flip());
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MIN_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_MAG_FILTER,GL_LINEAR);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_S,GL_CLAMP_TO_EDGE);
            glTexParameteri(GL_TEXTURE_2D,GL_TEXTURE_WRAP_T,GL_CLAMP_TO_EDGE);
            return tex;
        } finally {
            glBindTexture(GL_TEXTURE_2D,old);
            org.lwjgl.system.MemoryUtil.memFree(bytes);
        }
    }
    private void nis(int inW,int inH,int outW,int outH,float sharpness){
        int old=glGetInteger(GL_UNIFORM_BUFFER_BINDING);
        int indexed=glGetIntegeri(GL_UNIFORM_BUFFER_BINDING,0);
        try(var stack=MemoryStack.stackPush()){
            if(nisBuffer==0){
                nisBuffer=glGenBuffers();
                glBindBuffer(GL_UNIFORM_BUFFER,nisBuffer);
                var tables=stack.calloc(4144);
                tables.position(48).put(data("nis/coef_scaler")).put(data("nis/coef_usm"));
                glBufferData(GL_UNIFORM_BUFFER,tables.flip(),GL_DYNAMIC_DRAW);
            }
            glBindBufferBase(GL_UNIFORM_BUFFER,0,nisBuffer);
            var block=stack.malloc(48);
            block.putFloat((float)inW / (float)outW).putFloat((float)inH / (float)outH).putFloat(inW).putFloat(inH);
            float slider = Math.clamp(sharpness, 0.0f, 1.0f) - 0.5f;
            float maxScale = slider >= 0.0f ? 1.25f : 1.75f;
            float minScale = slider >= 0.0f ? 1.25f : 1.0f;
            float limitScale = slider >= 0.0f ? 1.25f : 1.0f;
            float strengthMin = Math.max(0.0f, 0.4f + slider * minScale * 1.2f);
            float strengthMax = 1.6f + slider * maxScale * 1.8f;
            float limitMin = Math.max(0.1f, 0.14f + slider * limitScale * 0.32f);
            float limitMax = 0.5f + slider * limitScale * 0.6f;
            block.putFloat(strengthMin).putFloat(0.0f).putFloat(strengthMax - strengthMin).putFloat(limitMin);
            block.putFloat(limitMax - limitMin).putFloat(0.0f).putFloat(slider).putFloat(0.0f);

            glBufferSubData(GL_UNIFORM_BUFFER,0,block.flip());
            draw();
        }finally{
            glBindBufferBase(GL_UNIFORM_BUFFER,0,indexed);
            glBindBuffer(GL_UNIFORM_BUFFER,old);
        }
    }

    void prepare(Settings.Mode mode,int aa,boolean cas,boolean generate) {
        if(generate)programs.computeIfAbsent("interpolate",Effects::link);
        if(mode==Settings.Mode.NIS)programs.computeIfAbsent("nis",Effects::link);
        if(mode==Settings.Mode.SGSR1)programs.computeIfAbsent("sgsr1",Effects::link);
        if(mode==Settings.Mode.SGSR2 || aa==2 || generate)programs.computeIfAbsent("motion",Effects::link);
        if(mode==Settings.Mode.SGSR2) {
            programs.computeIfAbsent("sgsr2_convert",Effects::link);
            programs.computeIfAbsent("sgsr2_upscale",Effects::link);
        }
        if(cas)programs.computeIfAbsent("cas",Effects::link);
        if(aa>0){
            if(area==0)area=table("Area",160,560,GL_RG8,2);
            if(search==0)search=table("Search",64,16,GL_R8,1);
            programs.computeIfAbsent("smaa_edge",Effects::link);
            programs.computeIfAbsent("smaa_weights",Effects::link);
            programs.computeIfAbsent("smaa_blend",Effects::link);
            if(aa==2)programs.computeIfAbsent("smaa_resolve",Effects::link);
        }
        if (vao==0) vao=glGenVertexArrays();
        programs.computeIfAbsent("copy",Effects::link);
        if (mode==Settings.Mode.FSR1) programs.computeIfAbsent("easu",Effects::link);
        if (mode==Settings.Mode.TAA || mode==Settings.Mode.TAAU) programs.computeIfAbsent("temporal",Effects::link);
        programs.computeIfAbsent("rcas",Effects::link);
    }
    private void texture(String name, int slot, int id) {
        glActiveTexture(GL_TEXTURE0+slot);
        glBindTexture(GL_TEXTURE_2D,id);
        glUniform1i(glGetUniformLocation(program,name),slot);
    }
    private void pass(String name, RenderTarget target, RenderTarget source) {
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,target.frameBufferId);
        glViewport(0,0,target.viewWidth,target.viewHeight);
        program=programs.get(name);
        glUseProgram(program);
        glUniform2i(loc("OutputSize"),target.viewWidth,target.viewHeight);
        texture("InSampler",0,source.getColorTextureId());
    }
    private static void draw() { glDrawArrays(GL_TRIANGLES,0,3); }
    private static void flag(int cap, boolean enabled) {
        if(enabled) glEnable(cap); else glDisable(cap);
    }
    private int loc(String name){return glGetUniformLocation(program,name);}
    private void controls(RenderTarget input,FilterTargets f,float cas) {
        glUniform4f(loc("cb.metrics"),1f/input.width,1f/input.height,input.width,input.height);
        glUniform4f(loc("cb.control"),f.aa==2?1+(f.frame&1):0,f.frame==0?0:1,cas,0);
    }
    private void sgParams(RenderTarget src,RenderTarget dest,float jx,float jy,float weight,float tanX){
        int w=src.width,h=src.height,ow=dest.viewWidth,oh=dest.viewHeight;
        float ratio=(float)ow/w;
        glUniform2f(loc("cb.renderSize"),w,h);
        glUniform2f(loc("cb.outputSize"),ow,oh);
        glUniform2f(loc("cb.renderSizeRcp"),1f/w,1f/h);
        glUniform2f(loc("cb.outputSizeRcp"),1f/ow,1f/oh);
        glUniform2f(loc("cb.jitterOffset"),jx*w,jy*h);
        glUniform2f(loc("cb.scaleRatio"),Math.min(1.99f,ratio),ratio);
        glUniform1f(loc("cb.cameraFovAngleHor"),2*(float)Math.atan(tanX));
        glUniform1f(loc("cb.minLerpContribution"),.1f);
        glUniform1f(loc("cb.reset"),weight>=1?1:0);
    }
    private RenderTarget antialias(RenderTarget source,FilterTargets f) {
        pass("smaa_edge",f.edges,source);
        texture("Color",0,source.getColorTextureId());
        controls(source,f,0);
        draw();
        pass("smaa_weights",f.weights,f.edges);
        texture("Edges",0,f.edges.getColorTextureId());
        texture("Area",1,area);
        texture("Search",2,search);
        controls(source,f,0);
        draw();
        pass("smaa_blend",f.blend,source);
        texture("Color",0,source.getColorTextureId());
        texture("Weights",1,f.weights.getColorTextureId());
        texture("Motion",2,(f.motion==null?source:f.motion).getColorTextureId());
        controls(source,f,0);
        draw();
        if(f.aa==1)return f.blend;
        int i=f.frame&1;
        pass("smaa_resolve",f.aaHistory[i],f.blend);
        texture("Color",0,f.blend.getColorTextureId());
        texture("History",1,f.aaHistory[i^1].getColorTextureId());
        texture("Motion",2,f.motion.getColorTextureId());
        controls(source,f,0);
        draw();
        return f.aaHistory[i];
    }

    void resolve(RenderTarget target, RenderTarget scene, RenderTarget output, RenderTarget old,
                 Matrix4f warp, float jx, float jy, float weight, Settings cfg, FilterTargets f, float tanX) {
        int sharpness=cfg.mode==Settings.Mode.NIS || cfg.mode==Settings.Mode.OFF?0:cfg.sharpness;
        int oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING), oldProgram=glGetInteger(GL_CURRENT_PROGRAM);
        int active=glGetInteger(GL_ACTIVE_TEXTURE), depthFunc=glGetInteger(GL_DEPTH_FUNC);
        boolean depth=glIsEnabled(GL_DEPTH_TEST), blend=glIsEnabled(GL_BLEND), cull=glIsEnabled(GL_CULL_FACE);
        boolean scissor=glIsEnabled(GL_SCISSOR_TEST), mask=glGetBoolean(GL_DEPTH_WRITEMASK);
        for(int i=0;i<4;i++){
            glActiveTexture(GL_TEXTURE0+i);
            bound[i]=glGetInteger(GL_TEXTURE_BINDING_2D);
        }
        try {
            glDisable(GL_BLEND); glDisable(GL_CULL_FACE); glDisable(GL_SCISSOR_TEST);
            glEnable(GL_DEPTH_TEST); glDepthFunc(GL_ALWAYS); glDepthMask(true);
            glBindVertexArray(vao);
            if(f.motion!=null){
                pass("motion",f.motion,scene);
                texture("Depth",1,scene.getDepthTextureId());
                glUniform2f(loc("Jitter"),jx,jy);
                try(var stack=MemoryStack.stackPush()){
                    glUniformMatrix4fv(loc("Warp"),false,warp.get(stack.mallocFloat(16)));
                }
                draw();
            }
            RenderTarget source=f.aa>0?antialias(scene,f):scene;
            if(f.converted!=null){
                pass("sgsr2_convert",f.converted,scene);
                texture("InputDepth",0,scene.getDepthTextureId());
                texture("InputVelocity",1,f.motion.getColorTextureId());
                sgParams(scene,target,jx,jy,weight,tanX);
                draw();
                pass("sgsr2_upscale",output,scene);
                texture("PrevOutput",0,old.getColorTextureId());
                texture("MotionDepthClipAlphaBuffer",1,f.converted.getColorTextureId());
                texture("InputColor",2,scene.getColorTextureId());
                sgParams(scene,target,jx,jy,weight,tanX);
                draw();
            }else if(old!=null) {
                pass("temporal",output,scene);
                texture("Depth",1,scene.getDepthTextureId());
                texture("History",2,old.getColorTextureId());
                texture("OldDepth",3,old.getDepthTextureId());
                glUniform2f(glGetUniformLocation(program,"Jitter"),jx,jy);
                glUniform1f(glGetUniformLocation(program,"Weight"),weight);
                try(var stack=MemoryStack.stackPush()) {
                    glUniformMatrix4fv(glGetUniformLocation(program,"Warp"),false,warp.get(stack.mallocFloat(16)));
                }
                draw();
            } else if(cfg.mode==Settings.Mode.NIS){
                pass("nis",output,source);
                nis(source.width,source.height,target.viewWidth,target.viewHeight,cfg.sharpness*.01f);
            } else if(cfg.mode==Settings.Mode.SGSR1){
                pass("sgsr1",output,source);
                texture("ps0",0,source.getColorTextureId());
                controls(source,f,0);
                draw();
            } else if(cfg.mode==Settings.Mode.FSR1) {
                pass("easu",output,source);
                glUniform4f(glGetUniformLocation(program,"con0"),scene.width/(float)target.viewWidth,
                    scene.height/(float)target.viewHeight,-.5f,-.5f);
                glUniform4f(glGetUniformLocation(program,"con1"),1f/scene.width,1f/scene.height,0,0);
                draw();
            }
            if(output!=null && old==null && cfg.mode!=Settings.Mode.FSR1 && cfg.mode!=Settings.Mode.NIS && cfg.mode!=Settings.Mode.SGSR1){
                pass("copy",output,source);
                texture("Depth",1,scene.getDepthTextureId());
                draw();
            }
            RenderTarget color=output==null?source:output;
            if(f.cas!=null){
                pass("cas",f.cas,color);
                texture("Color",0,color.getColorTextureId());
                controls(color,f,cfg.cas*.01f);
                draw();
                color=f.cas;
            }
            pass(sharpness==0?"copy":"rcas",target,color);
            texture("Depth",1,old==null || f.converted!=null?scene.getDepthTextureId():output.getDepthTextureId());
            if(sharpness!=0)glUniform4f(glGetUniformLocation(program,"con"),sharpness/100f,0,0,0);
            draw();
        } finally {
            for(int i=0;i<4;i++) {
                glActiveTexture(GL_TEXTURE0+i);
                glBindTexture(GL_TEXTURE_2D,bound[i]);
            }
            glActiveTexture(active); glBindVertexArray(oldVao); glUseProgram(oldProgram);
            glDepthFunc(depthFunc); glDepthMask(mask);
            flag(GL_BLEND,blend); flag(GL_CULL_FACE,cull); flag(GL_DEPTH_TEST,depth); flag(GL_SCISSOR_TEST,scissor);
            target.bindWrite(true);
        }
    }
    // The vanilla blit immediately after this call presents the real frame.
    void interpolate(RenderTarget real,FilterTargets f,int count,long window,long interval,boolean vsync) {
        int oldVao=glGetInteger(GL_VERTEX_ARRAY_BINDING),oldProgram=glGetInteger(GL_CURRENT_PROGRAM);
        int active=glGetInteger(GL_ACTIVE_TEXTURE),drawFbo=glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
        boolean depth=glIsEnabled(GL_DEPTH_TEST),blend=glIsEnabled(GL_BLEND),cull=glIsEnabled(GL_CULL_FACE);
        boolean scissor=glIsEnabled(GL_SCISSOR_TEST);
        for(int i=0;i<4;i++){
            glActiveTexture(GL_TEXTURE0+i);
            bound[i]=glGetInteger(GL_TEXTURE_BINDING_2D);
        }
        try {
            glDisable(GL_BLEND);glDisable(GL_CULL_FACE);glDisable(GL_SCISSOR_TEST);glDisable(GL_DEPTH_TEST);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,0);
            glBindVertexArray(vao);
            program=programs.get("interpolate");
            glUseProgram(program);
            texture("GuiSampler",0,real.getColorTextureId());
            texture("WorldSampler",1,f.latest.getColorTextureId());
            texture("InSampler",2,f.previous.getColorTextureId());
            texture("MotionSampler",3,f.motion.getColorTextureId());
            long start=System.nanoTime();
            for(int i=1;i<count;i++){
                glUniform1f(loc("Fraction"),(float)i/count);
                draw();
                org.lwjgl.glfw.GLFW.glfwSwapBuffers(window);
                if(!vsync){
                    long deadline=start+i*Math.min(4_000_000L,interval/count);
                    long remaining=deadline-System.nanoTime();
                    if(remaining>0)java.util.concurrent.locks.LockSupport.parkNanos(remaining);
                }
            }
        }finally{
            for(int i=0;i<4;i++){
                glActiveTexture(GL_TEXTURE0+i);
                glBindTexture(GL_TEXTURE_2D,bound[i]);
            }
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER,drawFbo);
            glActiveTexture(active);glBindVertexArray(oldVao);glUseProgram(oldProgram);
            flag(GL_BLEND,blend);flag(GL_CULL_FACE,cull);flag(GL_DEPTH_TEST,depth);flag(GL_SCISSOR_TEST,scissor);
        }
    }

    void close() {
        for(int id:programs.values())glDeleteProgram(id);
        programs.clear();
        if(area!=0)glDeleteTextures(area);
        if(search!=0)glDeleteTextures(search);
        if(nisBuffer!=0)glDeleteBuffers(nisBuffer);
        nisBuffer=area=search=0;
        if (vao!=0) glDeleteVertexArrays(vao);
        vao=0;
    }
}

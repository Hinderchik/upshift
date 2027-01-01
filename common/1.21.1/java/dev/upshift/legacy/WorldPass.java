package dev.upshift.legacy;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.logging.LogUtils;
import dev.upshift.legacy.mixin.TargetAccess;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import java.util.EnumMap;

public final class WorldPass {
    public static volatile Stereo stereo;
    private static final Effects effects = new Effects();
    private static final EnumMap<Stereo.Eye,WorldPass> views = new EnumMap<>(Stereo.Eye.class);
    private static WorldPass active;
    private static boolean broken, wasVR;
    private RenderTarget scene, target;
    private final FilterTargets filters=new FilterTargets();
    private float tanX;
    private final RenderTarget[] history = new RenderTarget[2];
    private final Matrix4f current=new Matrix4f(), previous=new Matrix4f(), inverse=new Matrix4f();
    private final Matrix4f warp=new Matrix4f(), jittered=new Matrix4f();
    private Vec3 pos;
    private Object level;
    private int index, sample;
    private int scaleLimit, adaptive, frames;
    private long started;
    private int desktopScale(int ceiling) {
        long now=System.nanoTime();
        if(!settings.dynamic || settings.mode==Settings.Mode.TAA || ceiling!=scaleLimit || started==0
                || now-started>3_000_000_000L || Minecraft.getInstance().screen!=null) {
            started=now;
            frames=0;
            adaptive=scaleLimit=ceiling;
        } else if(++frames>=30 || now-started>1_000_000_000L) {
            double ratio=(now-started)*1e-9*settings.target/frames;
            adaptive=Math.clamp(adaptive+(ratio>1.10?-5:ratio<.87?3:0),50,ceiling);
            started=now;
            frames=0;
        }
        return adaptive;
    }
    public static int displayScale() {
        var pass=views.get(Stereo.Eye.DESKTOP);
        return pass==null || pass.scene==null ? 100 : Math.round(100f*pass.scene.width/pass.target.viewWidth);
    }
    private float jx, jy, weight;
    private boolean temporal, valid;
    private Settings.Mode lastMode;
    private Stereo.Eye eye;
    private Settings settings;

    public static boolean inVR() { return stereo!=null && stereo.eye()!=Stereo.Eye.DESKTOP; }
    public static boolean failed() { return broken; }
    public static void reset() {
        for(var pass:views.values()) { pass.valid=false; pass.sample=0; pass.filters.frame=0; }
    }
    static RenderTarget allocate(int width,int height,boolean depth) {
        var t=new TextureTarget(width,height,depth,Minecraft.ON_OSX) {
            // Clear private attachments without changing Vivecraft's eye viewport.
            @Override public void clear(boolean mac) {
                bindWrite(false);
                try(var stack=org.lwjgl.system.MemoryStack.stackPush()) {
                    org.lwjgl.opengl.GL32C.glClearBufferfv(org.lwjgl.opengl.GL32C.GL_COLOR,0,stack.floats(0f,0f,0f,0f));
                    if(useDepth)org.lwjgl.opengl.GL32C.glClearBufferfv(org.lwjgl.opengl.GL32C.GL_DEPTH,0,stack.floats(1f,0f,0f,0f));
                }
                unbindWrite();
            }
        };
        t.setFilterMode(9729);
        return t;
    }
    private static float halton(int n,int base) {
        float value=0, step=1;
        for(;n>0;n/=base){step/=base;value+=step*(n%base);}
        return value;
    }
    private void prepare(Minecraft mc, Camera camera, Matrix4f view, Matrix4f projection) {
        boolean vr = eye!=Stereo.Eye.DESKTOP;
        int scale=settings.scale();
        if(!vr) scale=desktopScale(scale);
        else if(settings.mode!=Settings.Mode.TAA) scale=stereo.scale(scale);
        int w=Math.max(1,Math.round(target.viewWidth*scale*.01f));
        int h=Math.max(1,Math.round(target.viewHeight*scale*.01f));
        boolean taa=settings.temporal() && (!vr || stereo.temporal());
        boolean generate=!vr && settings.multiplier>1 && !Wizard.active();
        boolean sg=taa && settings.mode==Settings.Mode.SGSR2;
        int aa=taa ? 0 : vr && !stereo.temporal()? Math.min(1,settings.smaa):settings.smaa;
        boolean sharpen=settings.cas>0;
        tanX=1f/Math.abs(projection.m00());
        effects.prepare(settings.mode,aa,sharpen,generate);
        if(generate!=(filters.latest!=null) || aa!=filters.aa || sharpen!=(filters.cas!=null) || scene==null || w!=scene.width || h!=scene.height || lastMode!=settings.mode || taa!=temporal
                || (history[0]!=null
                && (history[0].width!=target.viewWidth || history[0].height!=target.viewHeight))) {
            release();
            scene=allocate(w,h,true);
            filters.allocate(w,h,target.viewWidth,target.viewHeight,aa,sg,sharpen,generate);
            if(sg){
                for(int i=0;i<2;i++)history[i]=FilterTargets.rgba16(target.viewWidth,target.viewHeight);
            } else if(taa) {
                history[0]=allocate(target.viewWidth,target.viewHeight,true);
                history[1]=allocate(target.viewWidth,target.viewHeight,true);
            } else if(settings.mode==Settings.Mode.FSR1 || settings.mode==Settings.Mode.SGSR1 || settings.mode==Settings.Mode.NIS || sharpen) {
                history[0]=allocate(target.viewWidth,target.viewHeight,false);
            }
            temporal=taa;
            lastMode=settings.mode;
        }
        if(mc.level!=level || pos==null || camera.getPosition().distanceToSqr(pos)>256) {
            valid=false; sample=0;
        }
        level=mc.level;
        jittered.set(projection);
        if(taa || aa==2 || generate) {
            int n=(sample++ & 7)+1;
            jx=(halton(n,2)-57f/128)/w;
            jy=(halton(n,3)-.5f)/h;
            if(aa==2){ jx=(filters.frame%2==0?.25f:-.25f)/w; jy=-jx*w/h; }
            if(!taa && aa!=2)jx=jy=0;
            current.set(projection).mul(view);
            var next=camera.getPosition();
            if(valid) {
                current.invert(inverse);
                warp.set(previous).translate((float)(next.x-pos.x),(float)(next.y-pos.y),(float)(next.z-pos.z)).mul(inverse);
            } else warp.identity();
            pos=next;
            previous.set(current);
            jittered.translation(jx*2,jy*2,0).mul(projection);
            weight=valid?(vr?stereo.currentWeight():.12f):1f;
        }
        scene.clear(Minecraft.ON_OSX);
        scene.bindWrite(true);
        ((TargetAccess)mc).upshift$target(scene);
        mc.gameRenderer.resetProjectionMatrix(jittered);
    }

    public static Matrix4f begin(Camera camera,Matrix4f view,Matrix4f projection) {
        Minecraft mc=Minecraft.getInstance();
        Settings cfg=Wizard.settings();
        Stereo.Eye eye=stereo==null?Stereo.Eye.DESKTOP:stereo.eye();
        boolean vr=eye!=Stereo.Eye.DESKTOP;
        if(wasVR!=vr){ close(); wasVR=vr; }
        if(broken || eye==Stereo.Eye.AUXILIARY || (cfg.mode==Settings.Mode.OFF && cfg.smaa==0 && cfg.cas==0 && (vr || cfg.multiplier==1)) || cfg.paused
                || Minecraft.useShaderTransparency() || mc.level==null) {
            if(eye!=Stereo.Eye.AUXILIARY && !views.isEmpty())close();
            return projection;
        }
        var pass=views.computeIfAbsent(eye,k->new WorldPass());
        pass.settings=cfg;
        pass.eye=eye;
        pass.target=mc.getMainRenderTarget();
        try {
            pass.prepare(mc,camera,view,projection);
            active=pass;
            return pass.jittered;
        } catch(RuntimeException e) {
            ((TargetAccess)mc).upshift$target(pass.target);
            pass.target.bindWrite(true);
            mc.gameRenderer.resetProjectionMatrix(projection);
            fail(e);
            return projection;
        }
    }

    // Vanilla clears full-size auxiliary buffers while the world is downscaled.
    // Restore the native eye target during that clear, then the scene viewport.
    public static RenderTarget auxiliary(boolean begin) {
        if(active==null)return null;
        var target=begin?active.target:active.scene;
        ((TargetAccess)Minecraft.getInstance()).upshift$target(target);
        return target;
    }

    public static void finish(Matrix4f projection,boolean complete) {
        var pass=active;
        if(pass==null)return;
        active=null;
        var mc=Minecraft.getInstance();
        ((TargetAccess)mc).upshift$target(pass.target);
        pass.target.bindWrite(true);
        mc.gameRenderer.resetProjectionMatrix(projection);
        if(!complete){pass.valid=false;return;}
        try {
            effects.resolve(pass.target,pass.scene,pass.history[pass.index],
                pass.temporal?pass.history[pass.index^1]:null,pass.warp,pass.jx,pass.jy,pass.weight,pass.settings,pass.filters,pass.tanX);
            if(pass.filters.latest!=null)pass.filters.capture(pass.target,pass.valid);
            pass.filters.frame++;
            if(pass.temporal)pass.index^=1;
            pass.valid=true;
            if(pass.eye!=Stereo.Eye.DESKTOP)stereo.finished(pass.eye);
        } catch(RuntimeException e) {
            fail(e);
        }
    }
    public static void present(Minecraft mc){
        var pass=views.get(Stereo.Eye.DESKTOP);
        if(pass==null || !pass.filters.pending)return;
        var f=pass.filters;
        f.pending=false;
        long now=System.nanoTime(),interval=now-f.lastTime;
        f.lastTime=now;
        if(interval>100_000_000L || mc.screen!=null || mc.getOverlay()!=null || !mc.isWindowActive()
                || mc.level!=pass.level || Wizard.active() || inVR() || broken
                || mc.getMainRenderTarget()!=pass.target || pass.target.viewWidth!=f.latest.width
                || pass.target.viewHeight!=f.latest.height)return;
        try {
            effects.interpolate(pass.target,f,pass.settings.multiplier,mc.getWindow().getWindow(),interval,
                mc.options.enableVsync().get());
        } catch(RuntimeException e) {
            fail(e);
        }
    }

    private static void fail(RuntimeException e) {
        broken=true;
        LogUtils.getLogger().error("Upshift disabled for this session",e);
    }
    private void release() {
        filters.close();
        if(scene!=null)scene.destroyBuffers();
        for(var t:history)if(t!=null)t.destroyBuffers();
        history[0]=history[1]=scene=null;
        index=sample=0;
        valid=false;
        level=null;
    }
    public static void close() {
        for(var view:views.values())view.release();
        views.clear();
        effects.close();
    }
}

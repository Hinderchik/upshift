package dev.upshift.legacy;

import com.mojang.blaze3d.pipeline.RenderTarget;
import static org.lwjgl.opengl.GL32C.*;

/** Each eye owns a complete set of intermediates, including temporal history. */
final class FilterTargets {
    RenderTarget motion, converted, edges, weights, blend, cas;
    final RenderTarget[] aaHistory=new RenderTarget[2];
    int aa, frame;
    RenderTarget previous, latest;
    boolean pending;
    long lastTime;
    void capture(RenderTarget world,boolean valid) {
        var temp=previous;
        previous=latest;
        latest=temp;
        glBindFramebuffer(GL_READ_FRAMEBUFFER,world.frameBufferId);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER,latest.frameBufferId);
        int w=latest.width,h=latest.height;
        glBlitFramebuffer(0,0,w,h,0,0,w,h,GL_COLOR_BUFFER_BIT,GL_NEAREST);
        world.bindWrite(true);
        pending=valid && frame>0;
    }

    static RenderTarget rgba16(int width,int height) {
        RenderTarget t=WorldPass.allocate(width,height,false);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(t.getColorTextureId());
        glTexImage2D(GL_TEXTURE_2D,0,GL_RGBA16F,width,height,0,GL_RGBA,GL_FLOAT,0L);
        com.mojang.blaze3d.platform.GlStateManager._bindTexture(0);
        t.clear(net.minecraft.client.Minecraft.ON_OSX);
        return t;
    }

    void allocate(int w,int h,int ow,int oh,int aa,boolean sgsr,boolean sharpen,boolean generate){
        this.aa=aa;
        if(generate){
            previous=WorldPass.allocate(ow,oh,false);
            latest=WorldPass.allocate(ow,oh,false);
        }
        if(aa==2 || sgsr || generate)motion=rgba16(w,h);
        if(sgsr)converted=rgba16(w,h);
        if(aa>0){
            edges=WorldPass.allocate(w,h,false);
            weights=WorldPass.allocate(w,h,false);
            blend=WorldPass.allocate(w,h,false);
            if(aa==2)for(int i=0;i<2;i++)aaHistory[i]=WorldPass.allocate(w,h,false);
        }
        if(sharpen)cas=WorldPass.allocate(ow,oh,false);
    }

    void close() {
        for(var t:new RenderTarget[]{latest,previous,motion,converted,edges,weights,blend,cas,aaHistory[0],aaHistory[1]})
            if(t!=null)t.destroyBuffers();
        motion=converted=edges=weights=blend=cas=aaHistory[0]=aaHistory[1]=null;
        previous=latest=null;
        pending=false;
        lastTime=0;
        frame=aa=0;
    }
}

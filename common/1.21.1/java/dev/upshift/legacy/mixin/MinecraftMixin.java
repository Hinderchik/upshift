package dev.upshift.legacy.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.upshift.legacy.*;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Unique private boolean upshift$f8, upshift$f9, upshift$loaded;

    @Inject(method="tick", at=@At("RETURN"))
    private void upshift$keys(CallbackInfo ci) {
        Minecraft mc=(Minecraft)(Object)this;
        if(mc.level==null) {
            if(upshift$loaded) WorldPass.close();
            upshift$loaded=false;
            return;
        }
        upshift$loaded=true;
        long handle=mc.getWindow().getWindow();
        boolean menu=InputConstants.isKeyDown(handle,GLFW.GLFW_KEY_F8);
        boolean pause=InputConstants.isKeyDown(handle,GLFW.GLFW_KEY_F9);
        if(mc.screen==null && mc.getOverlay()==null && mc.isWindowActive()) {
            if(menu && !upshift$f8) mc.setScreen(new SettingsScreen());
            else if(pause && !upshift$f9) Settings.get().paused=!Settings.get().paused;
            else SetupScreen.firstVisit(mc);
        }
        upshift$f8=menu;
        upshift$f9=pause;
    }

    @Inject(method="runTick", at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/pipeline/RenderTarget;blitToScreen(II)V"))
    private void upshift$present(boolean render,CallbackInfo ci){
        if(render)WorldPass.present((Minecraft)(Object)this);
    }

    @Inject(method="runTick", at=@At("RETURN"))
    private void upshift$sample(boolean render,CallbackInfo ci) {
        if(render) Wizard.frame();
    }

    @Inject(method="close", at=@At("HEAD"))
    private void upshift$release(CallbackInfo ci) { WorldPass.close(); }
}

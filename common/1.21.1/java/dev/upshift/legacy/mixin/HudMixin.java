package dev.upshift.legacy.mixin;

import dev.upshift.legacy.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.gui.Gui.class)
abstract class HudMixin {
    @Inject(method="render",at=@At("RETURN"))
    private void upshift$hud(net.minecraft.client.gui.GuiGraphics g,net.minecraft.client.DeltaTracker timer,CallbackInfo ci){
        Minecraft mc=Minecraft.getInstance();
        Settings cfg=Settings.get();
        if(!cfg.overlay || mc.options.hideGui || WorldPass.inVR() || Wizard.active() || mc.screen!=null)return;
        String mode=cfg.paused || WorldPass.failed() || Minecraft.useShaderTransparency()?"OFF":cfg.label()+" "+WorldPass.displayScale()+"%";
        g.drawString(mc.font, "UpShift  "+mode+"   "+mc.getFps()+" FPS",5,5,0xff33d8ff);
    }
}

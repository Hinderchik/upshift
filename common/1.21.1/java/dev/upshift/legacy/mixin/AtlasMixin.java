package dev.upshift.legacy.mixin;

import dev.upshift.legacy.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.texture.TextureAtlas.class)
abstract class AtlasMixin {
    @Unique private int upshift$animationTick;

    @Inject(method="cycleAnimationFrames",at=@At("HEAD"),cancellable=true)
    private void upshift$animations(CallbackInfo ci){
        int step=Settings.get().animationInterval;
        if((Settings.get().freezeUnfocused && !Minecraft.getInstance().isWindowActive()) || (step>1 && ++upshift$animationTick%step!=0))ci.cancel();
    }
}

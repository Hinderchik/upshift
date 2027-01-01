package dev.upshift.legacy.mixin;

import dev.upshift.legacy.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher.class)
abstract class BlockEntityCullMixin {
    @Inject(method="render",at=@At("HEAD"),cancellable=true)
    private void upshift$block(net.minecraft.world.level.block.entity.BlockEntity e,float t,
            com.mojang.blaze3d.vertex.PoseStack pose,net.minecraft.client.renderer.MultiBufferSource buffers,CallbackInfo ci){
        Settings cfg=Settings.get();
        int d=cfg.blockDistance;
        if(cfg.world && d>0 && !(e instanceof net.minecraft.world.level.block.entity.BeaconBlockEntity)
                && !e.getBlockPos().closerToCenterThan(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition(),d))ci.cancel();
    }
}

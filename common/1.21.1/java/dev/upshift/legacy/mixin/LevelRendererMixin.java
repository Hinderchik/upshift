package dev.upshift.legacy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.upshift.legacy.WorldPass;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
    @WrapOperation(method="renderLevel",at=@At(value="INVOKE",
        target="Lcom/mojang/blaze3d/pipeline/RenderTarget;clear(Z)V"))
    private void upshift$clearAuxiliary(RenderTarget target,boolean mac,Operation<Void> original) {
        if(WorldPass.auxiliary(true)==null) {
            original.call(target,mac);
            return;
        }
        try {
            original.call(target,mac);
        } finally {
            WorldPass.auxiliary(false).bindWrite(true);
        }
    }
}

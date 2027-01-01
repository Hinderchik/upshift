package dev.upshift.legacy.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.upshift.legacy.WorldPass;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @WrapOperation(method="renderLevel",at=@At(value="INVOKE",
        target="Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void upshift$world(LevelRenderer level, DeltaTracker time, boolean outline, Camera camera,
            GameRenderer game, LightTexture light, Matrix4f view, Matrix4f projection, Operation<Void> original) {
        Matrix4f adjusted = WorldPass.begin(camera,view,projection);
        boolean complete=false;
        try {
            original.call(level,time,outline,camera,game,light,view,adjusted);
            complete=true;
        } finally {
            WorldPass.finish(projection,complete);
        }
    }
    @Inject(method="close",at=@At("HEAD"))
    private void upshift$close(CallbackInfo ci){ WorldPass.close(); }
}

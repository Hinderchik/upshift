package dev.upshift.mixin;

import dev.upshift.setup.BenchmarkRun;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class SetupCameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void move(float forward, float up, float left);

    // Recomputed from the actual camera each frame. Never turn or move the player.
    @Inject(method = "update", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V", shift=At.Shift.AFTER))
    private void upshift$orbit(CallbackInfo ci) {
        if (!BenchmarkRun.active()) return;
        Camera camera = (Camera)(Object)this;
        double angle = BenchmarkRun.angle();
        float x = (float)Math.sin(angle), y = (float)(1 - Math.cos(angle));
        setRotation(camera.yRot() + x * 12f, Math.clamp(camera.xRot() + y * 2f, -89f, 89f));
        move(0, .025f * y, .06f * x);
    }
}
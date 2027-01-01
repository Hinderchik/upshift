package dev.upshift.legacy.mixin;
import dev.upshift.legacy.Wizard;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class CameraMixin {
    @Shadow protected abstract void setRotation(float yaw, float pitch);
    @Shadow protected abstract void move(float forward, float up, float left);

    // Recomputed from the actual camera each frame. Never turn or move the player.
    @Inject(method = "setup", at = @At("RETURN"))
    private void upshift$orbit(CallbackInfo ci) {
        if (!Wizard.active()) return;
        Camera camera = (Camera)(Object)this;
        double angle = Wizard.angle();
        float x = (float)Math.sin(angle), y = (float)(1 - Math.cos(angle));
        setRotation(camera.getYRot() + x * 12f, Math.clamp(camera.getXRot() + y * 2f, -89f, 89f));
        move(0, .025f * y, .06f * x);
    }
}
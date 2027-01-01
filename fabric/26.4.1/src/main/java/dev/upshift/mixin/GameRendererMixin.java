package dev.upshift.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import dev.upshift.render.FrameGenPresenter;
import dev.upshift.render.UpscaleManager;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value={GameRenderer.class})
public abstract class GameRendererMixin {
    @Shadow
    @Final
    @Mutable
    private RenderTarget mainRenderTarget;
    @Unique
    private RenderTarget upshift$windowTarget;

    /**
     * The window target (full-resolution render target) for use by other mixins.
     */
    public RenderTarget getUpshiftWindowTarget() {
        return this.upshift$windowTarget;
    }

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "renderLevel", index = 0,
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"))
    private org.joml.Matrix4f upshift$projection(org.joml.Matrix4f projection) {
        if (dev.upshift.gpu.Backend.current() == dev.upshift.gpu.Backend.NONE) return projection;
        return UpscaleManager.get().projectWorld(projection, this.upshift$windowTarget != null);
    }

    @Inject(method = "close", at = @At("HEAD"))
    private void upshift$release(CallbackInfo ci) {
        FrameGenPresenter.get().close();
        UpscaleManager.get().close();
    }

    @Inject(method={"renderLevel"}, at={@At(value="HEAD")}, cancellable=true)
    private void upshift$beginWorld(CallbackInfo ci) {
        if (dev.upshift.gpu.Backend.current() == dev.upshift.gpu.Backend.NONE) return;
        UpscaleManager.get().probeFps();
        if (UpscaleManager.get().menuFrame(this.mainRenderTarget)) {
            FrameGenPresenter.get().reset();
            ci.cancel();
            return;
        }
        RenderTarget internal;
        try {
            internal = UpscaleManager.get().beginWorld();
        } catch (RuntimeException error) {
            if (!dev.upshift.setup.BenchmarkRun.active()) throw error;
            dev.upshift.setup.BenchmarkRun.failed();
            dev.upshift.Upshift.LOG.warn("Setup target failed", error);
            return;
        }
        if (internal != null) {
            this.upshift$windowTarget = this.mainRenderTarget;
            this.mainRenderTarget = internal;
        }
    }

    @Inject(method={"renderLevel"}, at=@At(value="INVOKE", target="Lnet/minecraft/client/renderer/GameRenderer;render3dHud(Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lnet/minecraft/client/renderer/state/level/PlayerRenderState;Lnet/minecraft/client/renderer/state/OptionsRenderState;Z)V"))
    private void upshift$endWorld(CallbackInfo ci) {
        if (dev.upshift.gpu.Backend.current() == dev.upshift.gpu.Backend.NONE) return;
        RenderTarget scene = this.mainRenderTarget;
        RenderTarget window = this.upshift$windowTarget;
        if (window != null) {
            this.upshift$windowTarget = null;
            this.mainRenderTarget = window;

        }
        try {
            UpscaleManager.get().finishScene(scene, window);
        } catch (RuntimeException error) {
            if (!dev.upshift.setup.BenchmarkRun.active()) throw error;
            dev.upshift.setup.BenchmarkRun.failed();
            dev.upshift.Upshift.LOG.warn("Setup resolve failed", error);
            return;
        }
        if (dev.upshift.gpu.Backend.current() == dev.upshift.gpu.Backend.VULKAN) FrameGenPresenter.get().captureWorld();
        UpscaleManager.get().recordPose();
    }
}

package dev.upshift.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.upshift.render.FastUpscalePass;
import dev.upshift.render.FrameGenPresenter;
import dev.upshift.render.Fsr1Pass;
import dev.upshift.render.NisPass;
import dev.upshift.render.TaauPass;
import com.mojang.blaze3d.pipeline.PipelineCache;
import java.util.stream.Stream;
import net.minecraft.client.renderer.RenderPassLayouts;
import java.util.List;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value={RenderPipelines.class})
public abstract class RenderPipelinesMixin {
    @Inject(method = "staticPipelinesToPrecompile", at = @At("RETURN"), cancellable = true)
    private static void upshift$appendUpscalePipelines(CallbackInfoReturnable<Stream<PipelineCache.Key>> cir) {
        if (dev.upshift.gpu.Backend.current() != dev.upshift.gpu.Backend.VULKAN) return;
        List<RenderPipeline> temporal = TaauPass.pipelines();
        Stream<PipelineCache.Key> extra = Stream.of(FastUpscalePass.pipelines(), Fsr1Pass.pipelines(),
                NisPass.pipelines(), FrameGenPresenter.pipelines(), temporal)
            .flatMap(List::stream)
            .map(p -> new PipelineCache.Key(p, (temporal.contains(p)
                ? TaauPass.FLOAT_LAYOUT : RenderPassLayouts.COLOR_ONLY).subpass(0)));
        cir.setReturnValue(Stream.concat(cir.getReturnValue(), extra));
    }
}

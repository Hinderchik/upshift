package dev.upshift.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import org.lwjgl.system.MemoryStack;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;

public final class TaauPass {
    public static final RenderPassLayout FLOAT_LAYOUT =
        RenderPassLayout.simple("Upshift motion and history", GpuFormat.RGBA16_FLOAT);
    private static final RenderPipeline VELOCITY = pipeline("velocity", "VelocityParams",
        "DepthSampler", "CurrentSampler", "PreviousSampler");
    private static final RenderPipeline RESOLVE = pipeline("taau_resolve", "TaauParams",
        "ColorSampler", "HistorySampler", "MotionSampler");
    private final GpuTexture[] textures = new GpuTexture[2];
    private final GpuTextureView[] views = new GpuTextureView[2];
    private GpuBuffer velocityParams, resolveParams;
    private int index;
    private boolean valid;

    private static RenderPipeline pipeline(String name, String block, String... inputs) {
        var layout = BindGroupLayout.builder();
        for (String input : inputs) layout.withUniform(input, UniformType.COMBINED_IMAGE_SAMPLER);
        layout.withUniform(block, UniformType.UNIFORM_BUFFER);
        return RenderPipeline.builder()
            .withLocation(Identifier.parse("upshift:pipeline/" + name))
            .withVertexShader(Identifier.parse("upshift:core/screenquad"))
            .withFragmentShader(Identifier.parse("upshift:core/" + name))
            .withBindGroupLayout(layout.build()).withColorTargetState(ColorTargetState.DEFAULT)
            .withPrimitiveTopology(PrimitiveTopology.TRIANGLES).withCull(false).build();
    }

    public static List<RenderPipeline> pipelines() {
        return List.of(RESOLVE, VELOCITY);
    }

    public void invalidate() { valid = false; }

    public GpuTextureView lastOutput() { return valid ? views[index] : null; }

    private static GpuBuffer uniform(String label, int size) {
        return RenderSystem.getDevice().createBuffer(() -> label,
            GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_UNIFORM, size);
    }

    public void velocity(CommandEncoder encoder, GpuTextureView output, GpuTextureView depth,
                         GpuTextureView current, GpuTextureView previous, Matrix4f reprojection, float jitterX, float jitterY) {
        if (velocityParams == null) velocityParams = uniform("upshift/velocity", 80);
        try (var stack = MemoryStack.stackPush()) {
            var data = stack.calloc(80);
            reprojection.get(0, data);
            data.putFloat(64, previous == null ? 0f : 1f).putFloat(68, jitterX).putFloat(72, jitterY);
            encoder.writeToBuffer(velocityParams.slice(), data);
        }
        var samplers = RenderSystem.getSamplerCache();
        var linear = samplers.getClampToEdge(FilterMode.LINEAR);
        try (var pass = encoder.createRenderPass(() -> "upshift/velocity", FLOAT_LAYOUT, output, Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(VELOCITY, pass.activeSubpass()));
            pass.setUniform("DepthSampler", depth, samplers.getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("CurrentSampler", current, linear);
            pass.setUniform("PreviousSampler", previous == null ? current : previous, linear);
            pass.setUniform("VelocityParams", velocityParams);
            pass.draw(3, 1, 0, 0);
        }
    }

    public GpuTextureView resolve(CommandEncoder encoder, GpuTextureView current, GpuTextureView motion,
                                  int width, int height, float jitterX, float jitterY) {
        if (textures[0] == null || textures[0].getWidth(0) != width || textures[0].getHeight(0) != height) {
            releaseHistory();
            var device = RenderSystem.getDevice();
            for (int i = 0; i < 2; i++) {
                textures[i] = device.createTexture("upshift/history" + i,
                    GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT,
                    GpuFormat.RGBA16_FLOAT, width, height, 1, 1);
                views[i] = device.createTextureView(textures[i]);
            }
        }
        if (resolveParams == null) resolveParams = uniform("upshift/resolve", 16);
        try (var stack = MemoryStack.stackPush()) {
            var data = stack.malloc(16);
            data.putFloat(0.12f).putFloat(valid ? 1f : 0f).putFloat(jitterX).putFloat(jitterY).flip();
            encoder.writeToBuffer(resolveParams.slice(), data);
        }
        var samplers = RenderSystem.getSamplerCache();
        var linear = samplers.getClampToEdge(FilterMode.LINEAR);
        try (var pass = encoder.createRenderPass(() -> "upshift/resolve", FLOAT_LAYOUT, views[index ^ 1], Optional.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(RESOLVE, pass.activeSubpass()));
            pass.setUniform("ColorSampler", current, linear);
            pass.setUniform("MotionSampler", motion, samplers.getClampToEdge(FilterMode.NEAREST));
            pass.setUniform("HistorySampler", valid ? views[index] : current, linear);
            pass.setUniform("TaauParams", resolveParams);
            pass.draw(3, 1, 0, 0);
        }
        index ^= 1;
        valid = true;
        return views[index];
    }

    private void releaseHistory() {
        valid = false;
        for (int i = 0; i < 2; i++) {
            if (views[i] != null) views[i].close();
            if (textures[i] != null) textures[i].close();
            views[i] = null;
            textures[i] = null;
        }
    }

    public void close() {
        releaseHistory();
        if (resolveParams != null) resolveParams.close();
        if (velocityParams != null) velocityParams.close();
        resolveParams = velocityParams = null;
    }
}

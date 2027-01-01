package dev.upshift.input;

import dev.upshift.config.FrameGen;
import dev.upshift.config.FsrConfig;
import dev.upshift.config.Upscaler;
import dev.upshift.overlay.OverlayMode;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

public final class UpshiftScreen extends Screen {
    private static final Upscaler[] MODES = Arrays.stream(Upscaler.values())
        .filter(m -> m == Upscaler.OFF || m.isImplementedHere()).toArray(Upscaler[]::new);
    private final FsrConfig cfg = FsrConfig.get();
    private int page, row, top;

    public UpshiftScreen() {
        super(Component.literal("UpShift"));
    }

    private static <T> T step(T[] values, T current, int direction) {
        return values[Math.floorMod(Arrays.asList(values).indexOf(current) + direction, values.length)];
    }

    private static Component state(boolean on) {
        return Component.translatable(on ? "options.on" : "options.off");
    }

    private void option(String id, Supplier<?> value, IntConsumer change) {
        int y = top + 26 + row++ * 22;
        int x = width / 2 - 150;
        var name = Component.translatable("upshift.option." + id);
        Object current = value.get();
        var label = name.copy().append("  ").append(current instanceof Component c
            ? c : Component.literal(current.toString()).withColor(0x64E8FF));
        addRenderableWidget(Button.builder(Component.literal("<"), b -> adjust(change, -1))
            .bounds(x, y, 22, 20).tooltip(name).build());
        addRenderableWidget(Button.builder(label, b -> adjust(change, 1))
            .bounds(x + 24, y, 252, 20).tooltip(label).build());
        addRenderableWidget(Button.builder(Component.literal(">"), b -> adjust(change, 1))
            .bounds(x + 278, y, 22, 20).tooltip(name).build());
    }

    private void adjust(IntConsumer change, int delta) {
        change.accept(delta);
        cfg.save();
        rebuildWidgets();
    }

    @Override protected void init() {
        row = 0;
        top = (height - 210) / 2 + 14;
        String[] pages = {"upscaling", "frame_gen", "optimizations"};
        for (int i = 0; i < pages.length; i++) {
            int index = i;
            var tab = Component.translatable("upshift.page." + pages[i]);
            addRenderableWidget(Button.builder(tab, b -> {
                page = index;
                rebuildWidgets();
            }).bounds(width / 2 - 150 + i * 101, top, 98, 20).tooltip(tab).build()).active = i != page;
        }
        if (page == 0) {
            option("upscaler", () -> cfg.upscaler == Upscaler.TAA || (cfg.upscaler == Upscaler.TAAU && cfg.renderScale() == 1f) ? "Native TAA 100%" : cfg.upscaler.id().toUpperCase(java.util.Locale.ROOT), d -> {
                do {
                    cfg.upscaler = step(MODES, cfg.upscaler, d);
                } while (!dev.upshift.gpu.Capabilities.report().row(cfg.upscaler).ready());
                if (cfg.upscaler == Upscaler.TAA) {
                    cfg.applyQuality(dev.upshift.config.QualityMode.NATIVE);
                    cfg.dynamicScale = false;
                }
                cfg.upscalingPaused = cfg.sharpeningOnly = false;
                if (cfg.upscaler == Upscaler.SHARPENING) cfg.customScale = 1f;
            });
            option("scale", () -> Math.round(cfg.renderScale() * 100) + "%", d -> {
                if (cfg.upscaler == Upscaler.TAA) return;
                cfg.customScale = Math.clamp(Math.round(cfg.customScale * 100) + d, 25, 100) / 100f;
                cfg.dynamicScale = false;
                if (cfg.customScale < 1f) {
                    cfg.sharpeningOnly = false;
                    if (cfg.upscaler == Upscaler.SHARPENING) cfg.upscaler = Upscaler.FSR1;
                }
            });
            option("smaa", () -> cfg.upscaler.temporal() ? "—" : new String[]{"Off","1x","T2x"}[cfg.smaa],
                d -> { if (!cfg.upscaler.temporal()) cfg.smaa = Math.floorMod(cfg.smaa + d, 3); });
            option("cas", () -> cfg.casStrength + "%", d -> cfg.casStrength = Math.clamp(cfg.casStrength + d * 5, 0, 100));
            option("sharpness", () -> Math.round(cfg.sharpness * 10) / 10f,
                d -> cfg.sharpness = Math.clamp(Math.round(cfg.sharpness * 10) + d, 0, 30) / 10f);
            option("full_easu", () -> state(!cfg.fastUpscale), d -> cfg.fastUpscale = !cfg.fastUpscale);
        } else if (page == 1) {
            option("frame_gen", () -> state(cfg.frameGen == FrameGen.INTERNAL),
                d -> cfg.frameGen = cfg.frameGen == FrameGen.INTERNAL ? FrameGen.OFF : FrameGen.INTERNAL);
            option("fg_multiplier", () -> cfg.frameGenMultiplier + "×",
                d -> cfg.frameGenMultiplier = 2 + Math.floorMod(cfg.frameGenMultiplier - 2 + d, 3));
            option("fg_force", () -> state(cfg.frameGenForce), d -> cfg.frameGenForce = !cfg.frameGenForce);
            option("dynamic", () -> state(cfg.dynamicScale), d -> cfg.dynamicScale = cfg.upscaler != Upscaler.TAA && !cfg.dynamicScale);
            option("target_fps", () -> cfg.targetFps, d -> cfg.targetFps = Math.clamp(cfg.targetFps + d * 5, 20, 1000));
            option("overlay", () -> cfg.overlay, d -> cfg.overlay = step(OverlayMode.values(), cfg.overlay, d));
        } else {
            option("entity_cull", () -> cfg.entityCullDistance, d -> cfg.entityCullDistance = Math.clamp(cfg.entityCullDistance + d * 16, 0, 512));
            option("block_entity_cull", () -> cfg.blockEntityDistance, d -> cfg.blockEntityDistance = Math.clamp(cfg.blockEntityDistance + d * 16, 0, 256));
            option("particle_limit", () -> state(cfg.limitParticles), d -> cfg.limitParticles = !cfg.limitParticles);
            option("particle_distance", () -> cfg.particleDistance, d -> cfg.particleDistance = Math.clamp(cfg.particleDistance + d * 8, 0, 128));
            option("cache_text", () -> state(cfg.cacheText), d -> cfg.cacheText = !cfg.cacheText);
            option("throttle_ai", () -> state(cfg.throttleAi), d -> cfg.throttleAi = !cfg.throttleAi);
        }
        addRenderableWidget(Button.builder(Component.translatable("upshift.setup.menu"),
            b -> minecraft.gui.setScreen(new dev.upshift.setup.SetupScreen()))
            .bounds(width / 2 - 150, top + 162, 191, 20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
            .bounds(width / 2 + 44, top + 162, 106, 20).build());
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
        graphics.centeredText(font, title, width / 2, top - 14, 0xFF64E8FF);
    }
}

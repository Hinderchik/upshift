package dev.upshift.setup;

import dev.upshift.Upshift;
import dev.upshift.config.FsrConfig;
import dev.upshift.config.Upscaler;
import dev.upshift.gpu.Capabilities;
import dev.upshift.render.UpscaleManager;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;

import static dev.upshift.setup.BenchPlan.*;

/** Client thread only. Trial settings never replace the persistent config. */
public final class BenchmarkRun {
    private static BenchmarkRun running;
    private static final boolean[] rejected = new boolean[101];
    private final FsrConfig preview = FsrConfig.preview();
    private final BenchPlan samples = new BenchPlan();
    private final Minecraft mc = Minecraft.getInstance();
    private final Object level = mc.level;
    private final InactivityFpsLimit inactivity = mc.options.inactivityFpsLimit().get();
    private final int limit = mc.options.framerateLimit().get();
    private final boolean vsync = mc.options.enableVsync().get();
    private final Priority priority;
    private final int width = mc.getWindow().getWidth(), height = mc.getWindow().getHeight();
    final int hz;
    Result base, first, winner;
    int phase, scale;
    boolean aborted;
    private long start, last;
    private double gpu;
    private int gpuSamples;
    double liveMs;

    BenchmarkRun(Priority priority, int hz) {
        this.priority = priority;
        this.hz = hz;
    }

    public static boolean active() { return running != null; }
    public static FsrConfig settings() { return active() ? running.preview : FsrConfig.get(); }

    public static boolean blocked(Upscaler mode, float scale) {
        return mode == Upscaler.TAA ? rejected[100] :
            mode == Upscaler.TAAU && rejected[Math.clamp(Math.round(scale * 100), 0, 100)];
    }

    private static Upscaler mode(int percent) {
        return percent == 0 ? Upscaler.OFF : percent == 100 ? Upscaler.TAA : Upscaler.TAAU;
    }

    private boolean available(int percent) {
        return !rejected[percent] && Capabilities.report().row(mode(percent)).ready();
    }

    void begin() {
        running = this;
        try {
            mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            select(available(100) ? 100 : 0);
            start = last = System.nanoTime();
        } catch (RuntimeException error) {
            Upshift.LOG.warn("Could not start setup", error);
            abort();
        }
    }

    private void select(int percent) {
        scale = percent;
        preview.upscaler = mode(percent);
        preview.customScale = percent == 0 ? 1f : percent / 100f;
        samples.reset();
        UpscaleManager.get().resetTemporal();
    }

    void restore() {
        if (running != this) return;
        running = null;
        mc.options.inactivityFpsLimit().set(inactivity);
        mc.options.framerateLimit().set(limit);
        mc.options.enableVsync().set(vsync);
        UpscaleManager.get().resetTemporal();
    }

    private void abort() {
        aborted = true;
        restore();
    }

    public static void failed() {
        if (running == null) return;
        if (running.scale > 0) rejected[running.scale] = true;
        running.abort();
    }

    public static void frame() {
        if (!active()) return;
        try {
            running.measure(System.nanoTime());
        } catch (RuntimeException failure) {
            Upshift.LOG.warn("Setup interrupted", failure);
            failed();
        }
    }

    private void measure(long now) {
        if (mc.level != level || mc.player == null || mc.getWindow().isIconified()
                || width != mc.getWindow().getWidth() || height != mc.getWindow().getHeight()
                || !(mc.gui.screen() instanceof SetupScreen)) {
            abort();
            return;
        }
        long dt = now - last;
        last = now;
        var manager = UpscaleManager.get();
        if (dt > STALL || manager.active != preview.upscaler || (scale > 0 && !manager.hasPresented)) {
            Upshift.LOG.warn("Setup rejected {}%, frame {} ms", scale, dt / 1e6);
            failed();
            return;
        }
        liveMs = liveMs == 0 ? dt / 1e6 : .9 * liveMs + .1 * dt / 1e6;
        if (phase > 0) samples.add(dt);
        if (phase == 1 && mc.getGpuUtilization() > 0) {
            gpu += mc.getGpuUtilization();
            gpuSamples++;
        }
        if (now - start < (phase + 1) * PHASE) return;
        Result result = samples.finish(scale);
        if (phase > 0 && result == null) { abort(); return; }
        if (phase > 0) Upshift.LOG.info("Setup phase {} {}", phase, result);
        switch (++phase) {
            case 1 -> select(0);
            case 2 -> {
                base = result;
                int target = BenchPlan.first(priority, base, hz);
                select(candidate(target));
            }
            case 3 -> {
                first = result;
                int target = BenchPlan.next(priority, first, hz);
                select(candidate(target));
            }
            case 4 -> {
                winner = choose(base, first, result, hz);
                Upshift.LOG.info("Setup selected {} at {} Hz, GPU samples={} mean={}", winner, hz, gpuSamples, gpu / Math.max(1, gpuSamples));
                restore();
            }
        }
    }

    private int candidate(int desired) {
        if (available(desired)) return desired;
        int min = switch (priority) { case QUALITY -> 77; case BALANCE -> 67; case SPEED -> 50; };
        for (int p : new int[]{100,77,67,59,50})
            if (p >= min && available(p)) return p;
        return 0;
    }

    String bottleneck() {
        if (gpuSamples > 0) return gpu / gpuSamples >= 90 ? "gpu" : "cpu";
        if (first != null && first.scale() > 0 && first.scale() < 100 && first.fps() > base.fps() * 1.10)
            return "gpu";
        return "unknown";
    }

    double progress() { return Math.clamp((double)(System.nanoTime() - start) / (4 * PHASE), 0, 1); }
    public static double angle() {
        return active() ? (System.nanoTime() - running.start) * (2 * Math.PI / PHASE) : 0;
    }

    void apply(boolean world) {
        var cfg = FsrConfig.get();
        cfg.upscaler = mode(winner.scale());
        cfg.customScale = winner.scale() == 0 ? 1f : winner.scale() / 100f;
        cfg.quality = dev.upshift.config.QualityMode.nearest(cfg.customScale);
        cfg.dynamicScale = cfg.upscalingPaused = cfg.sharpeningOnly = false;
        cfg.smaa = cfg.casStrength = 0;
        cfg.sharpness = 0;
        if (world) {
            boolean speed = priority == Priority.SPEED;
            cfg.entityCullDistance = speed ? 64 : 128;
            cfg.blockEntityDistance = speed ? 40 : 64;
            cfg.limitParticles = cfg.throttleAi = true;
            cfg.particleDistance = speed ? 24 : 32;
            cfg.aiThrottleDistance = speed ? 32 : 48;
            cfg.aiThrottleInterval = speed ? 6 : 4;
        }
        cfg.wizardCompleted = true;
        cfg.save();
    }
}
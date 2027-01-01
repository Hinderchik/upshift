package dev.upshift.legacy;
import dev.upshift.setup.BenchPlan;

import net.minecraft.client.Minecraft;

import static dev.upshift.setup.BenchPlan.*;

/** Client thread only. Trial settings never replace the persistent config. */
public final class Wizard {
    private static Wizard running;
    private static final boolean[] rejected = new boolean[101];
    private final Settings preview = new Settings();
    private final BenchPlan samples = new BenchPlan();
    private final Minecraft mc = Minecraft.getInstance();
    private final Object level = mc.level;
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

    Wizard(Priority priority, int hz) {
        this.priority = priority;
        this.hz = hz;
    }

    public static boolean active() { return running != null; }
    public static Settings settings() { return active() ? running.preview : Settings.get(); }

    private static Settings.Mode mode(int percent) {
        return percent == 0 ? Settings.Mode.OFF : percent == 100 ? Settings.Mode.TAA : Settings.Mode.TAAU;
    }

    private boolean available(int percent) {
        return !rejected[percent] && !WorldPass.failed();
    }

    void begin() {
        running = this;
        try {
            mc.options.framerateLimit().set(260);
            mc.options.enableVsync().set(false);
            select(available(100) ? 100 : 0);
            start = last = System.nanoTime();
        } catch (RuntimeException error) {
            com.mojang.logging.LogUtils.getLogger().warn("Could not start setup", error);
            abort();
        }
    }

    private void select(int percent) {
        scale = percent;
        preview.mode = mode(percent);
        preview.percent = percent == 0 ? 100 : percent;
        preview.sharpness = 0;
        samples.reset();
        WorldPass.reset();
    }

    void restore() {
        if (running != this) return;
        running = null;
        mc.options.framerateLimit().set(limit);
        mc.options.enableVsync().set(vsync);
        WorldPass.reset();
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
            com.mojang.logging.LogUtils.getLogger().warn("Setup interrupted", failure);
            failed();
        }
    }

    private void measure(long now) {
        if (mc.level != level || mc.player == null || !mc.isWindowActive() || WorldPass.inVR()
                || width != mc.getWindow().getWidth() || height != mc.getWindow().getHeight()
                || !(mc.screen instanceof SetupScreen)) {
            abort();
            return;
        }
        long dt = now - last;
        last = now;
        if (dt > STALL || WorldPass.failed() || Minecraft.useShaderTransparency()) {
            com.mojang.logging.LogUtils.getLogger().warn("Setup rejected {}%, frame {} ms", scale, dt / 1e6);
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
        if (phase > 0) com.mojang.logging.LogUtils.getLogger().info("Setup phase {} {}", phase, result);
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
                com.mojang.logging.LogUtils.getLogger().info("Setup selected {} at {} Hz, GPU samples={} mean={}", winner, hz, gpuSamples, gpu / Math.max(1, gpuSamples));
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
        var cfg = Settings.get();
        cfg.mode = mode(winner.scale());
        cfg.percent = winner.scale() == 0 ? 100 : winner.scale();
        cfg.dynamic = cfg.paused = false;
        cfg.multiplier = 1;
        cfg.sharpness = cfg.cas = cfg.smaa = 0;
        if (world) {
            boolean speed = priority == Priority.SPEED;
            cfg.entityDistance = speed ? 64 : 128;
            cfg.blockDistance = speed ? 40 : 64;
            cfg.world = true;
            cfg.aiThrottleDistance = speed ? 32 : 48;
            cfg.aiThrottleInterval = speed ? 6 : 4;
            cfg.throttleAi = true;
            cfg.particleDistance = speed ? 24 : 32;
        }
        cfg.wizardCompleted = true;
        cfg.save();
    }
}
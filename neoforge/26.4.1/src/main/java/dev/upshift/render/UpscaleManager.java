package dev.upshift.render;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.Window;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.upshift.Upshift;
import dev.upshift.setup.BenchmarkRun;
import dev.upshift.config.FsrConfig;
import dev.upshift.config.Upscaler;
import dev.upshift.gpu.Capabilities;
import dev.upshift.gpu.CapabilityReport;
import dev.upshift.overlay.PerfStats;
import dev.upshift.perf.CpuTuner;
import dev.upshift.perf.PerfProfile;
import dev.upshift.render.FastUpscalePass;
import dev.upshift.render.Fsr1Pass;
import dev.upshift.render.NisPass;
import dev.upshift.render.TaauPass;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

public final class UpscaleManager {
    private static final UpscaleManager INSTANCE = new UpscaleManager();
    public final Fsr1Pass fsr1 = new Fsr1Pass();
    public final FastUpscalePass fast = new FastUpscalePass();
    public final NisPass nis = new NisPass();
    public final TaauPass taau = new TaauPass();
    public static final float[][] JITTER = new float[][]{{0.5f, 0.333f}, {0.25f, 0.667f}, {0.75f, 0.111f}, {0.125f, 0.444f}, {0.625f, 0.778f}, {0.375f, 0.222f}, {0.875f, 0.556f}, {0.062f, 0.889f}};
    public final int[] sizeScratch = new int[2];
    public boolean loggedTemporal;
    public int jitterIndex;
    public boolean hasPresented;
    public int menuReuseLeft;
    public static final int MENU_REUSE_FRAMES = 4;
    public boolean blurHandled;
    public GpuTexture intermediate;
    public GpuTextureView intermediateView;
    public int intermediateW = -1;
    public int intermediateH = -1;
    public RenderTarget worldTarget;
    public int worldW = -1;
    public int worldH = -1;
    public final Map<Long, CachedTarget> targetCache = new LinkedHashMap<Long, CachedTarget>(8, 0.75f, true);
    public long frameStartNs;
    public static final int CACHE_LIMIT = 3;
    public Upscaler active = Upscaler.OFF;
    public long lastProbeNs = System.nanoTime();
    public int measurePhase;
    private Upscaler loggedActive = Upscaler.OFF;

    // Motion vectors
    private GpuTexture velocityTexture;
    private GpuTextureView velocityView;
    private int velocityW = -1;
    private int velocityH = -1;
    private boolean velocityValid;

    private UpscaleManager() {
    }

    public static UpscaleManager get() {
        return INSTANCE;
    }

    public Upscaler activeUpscaler() {
        return this.active;
    }

    public void probeFps() {
        CpuTuner.get().onFrame();
        PerfStats.get().onFrame();
        if (BenchmarkRun.active()) return;
        long now = System.nanoTime();
        if (now - this.lastProbeNs < 5000000000L) {
            return;
        }
        this.lastProbeNs = now;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        if (Boolean.getBoolean("upshift.measure") || Files.exists(Path.of("upshift-measure.flag", new String[0]), new LinkOption[0])) {
            int phase = this.measurePhase++ % 3;
            FsrConfig config = BenchmarkRun.settings();
            config.upscaler = phase == 0 ? Upscaler.OFF : Upscaler.FSR1;
            config.fastUpscale = phase != 2;
            Upshift.LOG.info("measure phase {}: {}", (Object)phase, (Object)(phase == 0 ? "off" : (phase == 1 ? "fast single pass" : "full EASU + RCAS")));
        }
        int[] internal = this.internalSize(minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight());
        Upshift.LOG.info("fps={} frame={}ms work={}ms profile={} upscaler={} scale={}x{}", new Object[]{minecraft.getFps(), String.format(Locale.ROOT, "%.1f", CpuTuner.get().averageFrameMs()), String.format(Locale.ROOT, "%.1f", CpuTuner.get().workMs()), BenchmarkRun.settings().profile, BenchmarkRun.settings().upscaler, internal[0], internal[1]});
    }

    public void resetTemporal() {
        taau.invalidate();
        previousPosition = null;
        phase = jitterIndex = 0;
        hasPresented = false;
        FrameGenPresenter.get().discardHistory();
    }

    public float activeScale() {
        return active == Upscaler.OFF || active == Upscaler.TAA || active == Upscaler.SHARPENING ? 1f : BenchmarkRun.settings().renderScale();
    }

    public int[] internalSize(int windowWidth, int windowHeight) {
        float scale = activeScale();
        this.sizeScratch[0] = Math.max(1, Math.round((float)windowWidth * scale));
        this.sizeScratch[1] = Math.max(1, Math.round((float)windowHeight * scale));
        return this.sizeScratch;
    }

    // Render-thread scratch. velocity() copies the matrix into its uniform buffer synchronously.
    private final Matrix4f viewProjection = new Matrix4f();
    private final Matrix4f inverseViewProjection = new Matrix4f();
    private final Matrix4f reprojection = new Matrix4f();
    private final Matrix4f currentProjection = new Matrix4f();
    private final Matrix4f previousViewProjection = new Matrix4f();
    private final Matrix4f jittered = new Matrix4f();
    private net.minecraft.world.phys.Vec3 previousPosition;
    private java.lang.ref.WeakReference<Object> lastLevel = new java.lang.ref.WeakReference<>(null);
    private float jitterX, jitterY;

    private final VulkanFilters filters = new VulkanFilters();
    private int antiAliasing;
    private int cas;
    private int phase;
    private boolean hasEffects;

    public Matrix4f projectWorld(Matrix4f projection, boolean scaled) {
        currentProjection.set(projection);
        jitterX = jitterY = 0;
        if (!scaled || (!active.temporal() && antiAliasing != 2)) return projection;
        if (antiAliasing == 2) {
            float quarter = (phase & 1) == 0 ? 0.25f : -0.25f;
            jitterX = quarter / worldW;
            jitterY = -quarter / worldH;
        } else if (active == Upscaler.TAA) {
            int sample = jitterIndex++ & 7;
            jitterX = FrameGenMath.nativeJitter(sample, 2) / worldW;
            jitterY = FrameGenMath.nativeJitter(sample, 3) / worldH;
        } else {
            float[] sample = JITTER[jitterIndex++ & 7];
            jitterX = (sample[0] - 0.5f) / worldW;
            jitterY = (sample[1] - 0.5f) / worldH;
        }
        return FrameGenMath.jitter(projection, jitterX, jitterY, jittered);
    }

    public void finishScene(RenderTarget scene, RenderTarget window) {
        velocityValid = false;
        boolean temporal = window != null && (active == Upscaler.TAAU || active == Upscaler.TAA);
        if (!temporal) taau.invalidate();
        GpuTextureView color = scene.getColorTextureView();
        var fg = FrameGenPresenter.get();
        boolean cut = false;
        if ((window != null && (active.temporal() || antiAliasing == 2)) || fg.generationEnabled()) {
            var minecraft = Minecraft.getInstance();
            var camera = minecraft.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
            var position = camera.pos;
            cut = previousPosition == null || lastLevel.get() != minecraft.level
                || position.distanceToSqr(previousPosition) > 256
                || velocityW != scene.width || velocityH != scene.height;
            if (cut) {
                taau.invalidate();
                fg.discardHistory();
            }
            viewProjection.set(currentProjection).mul(camera.viewRotationMatrix);
            try {
                ensureVelocity(scene.width, scene.height);
                if (velocityView != null) {
                    var origin = cut ? position : previousPosition;
                    // Subtract in double precision before converting to camera-relative floats.
                    Matrix4f warp = FrameGenMath.reproject(viewProjection, cut ? viewProjection : previousViewProjection,
                        position.x - origin.x, position.y - origin.y, position.z - origin.z,
                        inverseViewProjection, reprojection);
                    CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
                    taau.velocity(encoder, velocityView, scene.getDepthTextureView(), color,
                        fg.generationEnabled() ? fg.previousWorld() : taau.lastOutput(), warp, jitterX, jitterY);
                    velocityValid = true;
                    if (temporal) color = taau.resolve(encoder, color, velocityView,
                        scene.width, scene.height, jitterX, jitterY);
                }
            } catch (RuntimeException failure) {
                BenchmarkRun.failed();
                taau.invalidate();
                fg.discardHistory();
                Upshift.LOG.error("Temporal pass failed", failure);
            }
            if (temporal && !velocityValid) BenchmarkRun.failed();
            previousPosition = position;
            previousViewProjection.set(viewProjection);
            if (cut) lastLevel = new java.lang.ref.WeakReference<>(minecraft.level);
        } else {
            previousPosition = null;
            lastLevel.clear();
        }
        if (window == null) {
            if (hasEffects) filters.close();
            hasEffects = false;
            return;
        }
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        boolean compute = active.compute() || antiAliasing != 0;
        if (compute || cas > 0) {
            filters.configure(active, antiAliasing, cas > 0, scene.width, scene.height,
                window.width, window.height, cut, currentProjection, jitterX, jitterY);
            hasEffects = true;
        } else if (hasEffects) {
            filters.close();
            hasEffects = false;
        }
        if (compute) {
            if ((active.temporal() || antiAliasing == 2) && !velocityValid) {
                throw new IllegalStateException("Missing motion input for " + active);
            }
            color = filters.process(color, scene.getDepthTextureView(), getVelocityView(), BenchmarkRun.settings().sharpness);
            phase++;
        }
        // Native resolve stores depth in RGBA16F alpha. The final copy converts to
        // the window format and forces opaque alpha, without a sharpening kernel.
        boolean nativeAA = temporal && scene.width == window.width && scene.height == window.height;
        if (active.compute() || active == Upscaler.OFF || nativeAA) {
            if (cas > 0) color = filters.sharpen(color, cas / 100f);
            fast.copy(encoder, color, window.getColorTextureView());
            hasPresented = !fast.isBroken();
        } else {
            hasPresented = present(window, color);
            if (hasPresented && cas > 0) {
                var sharpened = filters.sharpen(window.getColorTextureView(), cas / 100f);
                fast.copy(encoder, sharpened, window.getColorTextureView());
            }
        }
    }

    public boolean scalingActive() {
        var config = BenchmarkRun.settings();
        if (config.upscalingPaused) return false;
        return active == Upscaler.TAA || active == Upscaler.TAAU || cas > 0 || antiAliasing != 0 || active == Upscaler.SHARPENING
            || active.compute() || (active.isImplementedHere() && config.renderScale() < 1f);
    }

    public RenderTarget beginWorld() {
        this.frameStartNs = System.nanoTime();
        FsrConfig config = BenchmarkRun.settings();
        if (!config.profileApplied) {
            config.profileApplied = true;
            if (config.schema < 3) {
                PerfProfile chosen = CpuTuner.firstRunProfile(Capabilities.report().gpu());
                config.schema = 3;
                CpuTuner.get().apply(chosen);
                Upshift.LOG.info("first launch on {}: {} profile applied", (Object)Capabilities.report().gpu().describe(), (Object)chosen.id());
            }
        }
        // If upscaling is paused via hotkey, disable it immediately
        if (config.upscalingPaused) {
            this.active = Upscaler.OFF;
            this.hasPresented = false;
            return null;
        }
        var next = this.resolve(config);
        boolean vk = dev.upshift.gpu.Backend.current() == dev.upshift.gpu.Backend.VULKAN;
        if (!vk && next != Upscaler.TAA) next = Upscaler.OFF;
        if (BenchmarkRun.blocked(next, config.renderScale())) next = Upscaler.OFF;
        int aa = !vk || next.temporal() ? 0 : config.smaa;
        int strength = vk ? config.casStrength : 0;
        if (active != next || aa != antiAliasing || cas != strength) {
            phase = jitterIndex = 0;
            previousPosition = null;
            hasPresented = false;
        }
        antiAliasing = aa;
        cas = strength;
        active = next;
        if ((active == Upscaler.NIS && nis.isBroken()) || ((active == Upscaler.TAAU || active == Upscaler.TAA) && fast.isBroken())
                || (active == Upscaler.SHARPENING && fsr1.isBroken())
                || (active == Upscaler.FSR1 && (config.fastUpscale ? fast.isBroken() : fsr1.isBroken()))) {
            active = Upscaler.OFF;
        }
        if (!this.scalingActive()) {
            return null;
        }
        if (config.menuBoost && !this.blurHandled) {
            this.blurHandled = true;
            CpuTuner.get().dropMenuBlur();
        }
        Window window = Minecraft.getInstance().getWindow();
        int[] internal = internalSize(window.getWidth(), window.getHeight());
        try {
            this.ensureWorldTarget(internal[0], internal[1]);
            return this.worldTarget;
        }
        catch (Throwable t) {
            Upshift.LOG.error("could not allocate the internal render target; staying at native resolution", t);
            this.active = Upscaler.OFF;
            return null;
        }
    }

    public boolean menuFrame(RenderTarget window) {
        if (BenchmarkRun.active() || active.compute() || antiAliasing != 0 || cas > 0) return false;
        if (!(BenchmarkRun.settings().menuBoost && this.hasPresented && this.worldTarget != null && this.active.isSpatial() && this.scalingActive())) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.gui.screen() == null) {
            this.menuReuseLeft = 0;
            return false;
        }
        if (this.menuReuseLeft <= 0) {
            double work = CpuTuner.get().workMs();
            this.menuReuseLeft = (work > 6.0 ? 2 : 4) - 1;
            return false;
        }
        GpuTextureView source = this.active == Upscaler.TAAU && this.taau.lastOutput() != null ? this.taau.lastOutput() : this.worldTarget.getColorTextureView();
        try {
            if (!this.present(window, source)) {
                this.menuReuseLeft = 0;
                return false;
            }
            --this.menuReuseLeft;
            PerfStats.get().onMenuFrame();
            return true;
        }
        catch (Throwable t) {
            this.menuReuseLeft = 0;
            Upshift.LOG.error("could not reuse the world image behind a screen; menus render normally", t);
            return false;
        }
    }

    public void recordPose() {
        long start = this.frameStartNs;
        this.frameStartNs = 0L;
        if (start == 0L) {
            return;
        }
        double workMs = (double)(System.nanoTime() - start) / 1000000.0;
        CpuTuner.get().recordWork(workMs);
    }

    public boolean present(RenderTarget main, GpuTextureView source) {
        int inW = this.worldTarget.width;
        int inH = this.worldTarget.height;
        int outW = main.width;
        int outH = main.height;

        CommandEncoder encoder = RenderSystem.getDevice().createCommandEncoder();
        if (this.active == Upscaler.TAAU) {
            this.fast.upscale(encoder, source, inW, inH, main.getColorTextureView(), BenchmarkRun.settings().sharpness);
            if (this.fast.isBroken()) {
                this.active = Upscaler.OFF;
                return false;
            }
            if (!this.loggedTemporal) {
                this.loggedTemporal = true;
                Upshift.LOG.info("temporal resolve active: {}x{} internal -> {}x{} window, depth and motion reprojection", new Object[]{inW, inH, outW, outH});
            }
        } else if (this.active == Upscaler.NIS) {
            this.nis.upscale(encoder, source, inW, inH, main.getColorTextureView(), outW, outH, BenchmarkRun.settings().sharpness);
            if (this.nis.isBroken()) {
                this.active = Upscaler.OFF;
                return false;
            }
        } else if (this.active == Upscaler.FSR1 && BenchmarkRun.settings().fastUpscale) {
            this.fast.upscale(encoder, source, inW, inH, main.getColorTextureView(), BenchmarkRun.settings().sharpness);
            if (this.fast.isBroken()) {
                this.active = Upscaler.OFF;
                return false;
            }
        } else if (this.active == Upscaler.SHARPENING) {
            this.fsr1.rcas(encoder, source, main.getColorTextureView(), BenchmarkRun.settings().sharpness);
            if (this.fsr1.isBroken()) {
                this.active = Upscaler.OFF;
                return false;
            }
        } else {
            this.ensureIntermediate(outW, outH);
            this.fsr1.easu(encoder, source, inW, inH, this.intermediateView, outW, outH);
            if (this.fsr1.isBroken()) {
                this.active = Upscaler.OFF;
                return false;
            }
            this.fsr1.rcas(encoder, this.intermediateView, main.getColorTextureView(), BenchmarkRun.settings().sharpness);
            if (this.fsr1.isBroken()) {
                this.active = Upscaler.OFF;
                return false;
            }
        }
        if (loggedActive != active) {
            loggedActive = active;
            Upshift.LOG.info("{} active: {}x{} internal -> {}x{} window", active.id(), inW, inH, outW, outH);
        }
        return true;
    }

    private Upscaler resolve(FsrConfig config) {
        Upscaler requested = config.upscaler;
        if (requested == Upscaler.TAAU && config.renderScale() == 1f) requested = Upscaler.TAA;
        if (dev.upshift.gpu.Backend.current() == dev.upshift.gpu.Backend.OPENGL && requested != Upscaler.TAA) return Upscaler.OFF;
        if (requested == Upscaler.OFF) {
            return Upscaler.OFF;
        }
        if (requested == Upscaler.SHARPENING) {
            if (config.customScale < 1.0f) {
                Upshift.LOG.warn("SHARPENING upscaler requires 100% scale, falling back to FSR1");
                return Upscaler.FSR1;
            }
            return Upscaler.SHARPENING;
        }
        CapabilityReport report = Capabilities.report();
        if (requested.isImplementedHere() && report.row(requested).ready()) return requested;
        if (!config.autoFallback) return Upscaler.OFF;
        if (report.row(Upscaler.NIS).ready()) return Upscaler.NIS;
        return report.row(Upscaler.FSR1).ready() ? Upscaler.FSR1 : Upscaler.OFF;
    }

    public void ensureWorldTarget(int width, int height) {
        long key = (long)width << 32 | (long)height & 0xFFFFFFFFL;
        CachedTarget cached = this.targetCache.get(key);
        if (cached == null) {
            cached = new CachedTarget((RenderTarget)new TextureTarget("upshift/world", width, height, GpuFormat.RGBA8_UNORM, GpuFormat.D32_FLOAT));
            this.targetCache.put(key, cached);
        }
        if (this.worldTarget != cached.target) {
            this.worldTarget = cached.target;
            this.worldW = width;
            this.worldH = height;
        }
        this.retireUnused(key);
    }

    private void retireUnused(long currentKey) {
        if (this.targetCache.size() <= CACHE_LIMIT) {
            return;
        }
        Iterator<Map.Entry<Long, CachedTarget>> iterator = this.targetCache.entrySet().iterator();
        while (iterator.hasNext() && this.targetCache.size() > CACHE_LIMIT) {
            Map.Entry<Long, CachedTarget> entry = iterator.next();
            CachedTarget candidate = entry.getValue();
            if (entry.getKey() == currentKey) continue;
            candidate.target.destroyBuffers();
            iterator.remove();
        }
    }

    private void ensureIntermediate(int width, int height) {
        if (this.intermediateView != null && this.intermediateW == width && this.intermediateH == height) {
            return;
        }
        this.closeIntermediate();
        GpuDevice device = RenderSystem.getDevice();
        int usage = 12;
        this.intermediate = device.createTexture("upshift/easu", usage, GpuFormat.RGBA8_UNORM, width, height, 1, 1);
        this.intermediateView = device.createTextureView(this.intermediate);
        this.intermediateW = width;
        this.intermediateH = height;
    }

    private void closeIntermediate() {
        if (this.intermediateView != null) {
            this.intermediateView.close();
            this.intermediateView = null;
        }
        if (this.intermediate != null) {
            this.intermediate.close();
            this.intermediate = null;
        }
        this.intermediateW = -1;
        this.intermediateH = -1;
    }

    public void close() {
        this.closeIntermediate();
        this.closeVelocity();
        this.taau.close();
        filters.close();
        this.hasPresented = false;
        this.menuReuseLeft = 0;
        this.fsr1.close();
        this.fast.close();
        this.nis.close();
        this.worldTarget = null; // Owned by targetCache.
        for (CachedTarget cached : this.targetCache.values()) {
            cached.target.destroyBuffers();
        }
        this.targetCache.clear();

        this.worldW = -1;
        this.worldH = -1;
    }

    private void closeVelocity() {
        this.velocityValid = false;
        if (this.velocityView != null) {
            this.velocityView.close();
            this.velocityView = null;
        }
        if (this.velocityTexture != null) {
            this.velocityTexture.close();
            this.velocityTexture = null;
        }
        this.velocityW = -1;
        this.velocityH = -1;
    }

    public GpuTextureView getVelocityView() {
        return this.velocityValid ? this.velocityView : null;
    }

    public boolean hasVelocity() {
        return this.velocityValid && this.velocityView != null;
    }

    private void ensureVelocity(int width, int height) {
        if (this.velocityView != null && this.velocityW == width && this.velocityH == height) {
            return;
        }
        this.closeVelocity();
        try {
            GpuDevice device = RenderSystem.getDevice();
            this.velocityTexture = device.createTexture("upshift/velocity", 12, GpuFormat.RGBA16_FLOAT, width, height, 1, 1);
            this.velocityView = device.createTextureView(this.velocityTexture);
            this.velocityW = width;
            this.velocityH = height;
        }
        catch (Throwable t) {
            Upshift.LOG.error("could not allocate velocity texture", t);
        }
    }

    private static final class CachedTarget {
        private final RenderTarget target;

        private CachedTarget(RenderTarget target) {
            this.target = target;
        }
    }
}

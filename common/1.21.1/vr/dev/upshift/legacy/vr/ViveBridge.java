package dev.upshift.legacy.vr;

import dev.upshift.legacy.*;
import org.vivecraft.api.client.VRClientAPI;
import org.vivecraft.api.client.VRRenderingAPI;
import com.google.gson.Gson;
import java.nio.file.*;
import java.io.IOException;

public final class ViveBridge implements Stereo {
    private static final Path FILE = Path.of("config","upshift-vr-1.21.1.json");
    private boolean enabled = true, auto = true, temporal = true;
    private int hz = 90, weight = 8;
    private transient int scale = 100, frames;
    private transient long start, total;
    private transient boolean paired;

    static void install() {
        ViveBridge bridge = null;
        if (Files.exists(FILE)) try {
            bridge = new Gson().fromJson(Files.readString(FILE), ViveBridge.class);
        } catch (Exception e) { System.getLogger("Upshift VR").log(System.Logger.Level.WARNING,"Invalid settings",e); }
        if (bridge == null) bridge = new ViveBridge();
        bridge.hz = Math.clamp(bridge.hz, 30, 180);
        bridge.weight = Math.clamp(bridge.weight, 2, 25);
        WorldPass.stereo = bridge;
    }

    @Override public Eye eye() {
        if (!VRClientAPI.instance().isVRActive()) {
            total = start = frames = 0;
            scale = 100;
            return Eye.DESKTOP;
        }
        var pass = VRRenderingAPI.instance().getCurrentRenderPass();
        if (pass == null || !enabled) return Eye.AUXILIARY;
        return switch (pass) {
            case LEFT -> Eye.LEFT;
            case RIGHT -> Eye.RIGHT;
            default -> Eye.AUXILIARY;
        };
    }

    @Override public int scale(int ceiling) {
        if (eye() == Eye.LEFT) {
            long now = System.nanoTime();
            if (paired && auto && start != 0 && now - start < 250_000_000L) {
                total += now - start;
                if (++frames >= 45) {
                    double ratio = total * (double)hz / (1e9 * frames);
                    scale = Math.clamp(scale + (ratio > 1.08 ? -5 : ratio < .87 ? 3 : 0), 50, ceiling);
                    total = frames = 0;
                }
            } else {
                total = frames = 0;
                scale = ceiling;
            }
            start = now;
            paired = false;
        }
        return Math.min(scale, ceiling);
    }
    @Override public void finished(Eye eye) {
        if (eye == Eye.RIGHT && start != 0) paired = true;
    }
    @Override public float currentWeight() { return weight / 100f; }
    @Override public boolean temporal() { return temporal; }
    @Override public String value(int index) {
        return switch (index) {
            case 0 -> Boolean.toString(enabled);
            case 1 -> Boolean.toString(auto);
            case 2 -> hz + " Hz";
            case 3 -> Boolean.toString(temporal);
            default -> weight + "%";
        };
    }
    @Override public void cycle(int index) {
        switch (index) {
            case 0 -> enabled = !enabled;
            case 1 -> auto = !auto;
            case 2 -> hz = switch(hz){case 72->80; case 80->90; case 90->120; case 120->144; default->72;};
            case 3 -> temporal = !temporal;
            case 4 -> weight = weight >= 25 ? 2 : weight + 1;
        }
        try {
            Files.createDirectories(FILE.getParent());
            Files.writeString(FILE, new Gson().toJson(this));
        } catch (IOException e) { System.getLogger("Upshift VR").log(System.Logger.Level.ERROR,"Cannot save settings",e); }
    }
}

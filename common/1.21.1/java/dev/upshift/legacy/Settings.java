package dev.upshift.legacy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.nio.file.*;
import java.io.IOException;

public final class Settings {
    public enum Mode { OFF, TAA, TAAU, FSR1, LINEAR, NIS, SGSR1, SGSR2 }
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Path.of("config", "upshift-1.21.1.json");
    private static Settings current = new Settings();
    public Mode mode = Mode.TAAU;
    public int percent = 67, sharpness = 25, target = 60;
    public boolean wizardCompleted, dynamic, overlay, world;
    public int entityDistance = 128, particleDistance = 32, blockDistance = 64;
    public volatile boolean throttleAi;
    public volatile int aiThrottleDistance=48, aiThrottleInterval=4;
    public int multiplier=1;
    public int animationInterval=1, smaa, cas;
    public boolean cacheWidths, freezeUnfocused=true, cullInvisible;
    public int particleBudget=1500, typeBudget=400;

    void preset(int level){
        mode=switch(level){case 0->Mode.TAA;case 1->Mode.TAAU;default->Mode.SGSR1;};
        percent=level==0?100:level==1?67:59;
        sharpness=level==0?0:25;
        dynamic=level==2;
        paused=false;
        multiplier=1;
        smaa=cas=0;
    }
    public transient boolean paused;

    public static Settings get() { return current; }
    public static void load() {
        if (!Files.exists(FILE)) return;
        try (var in = Files.newBufferedReader(FILE)) {
            var loaded = JSON.fromJson(in, Settings.class);
            if (loaded == null || loaded.mode == null) return;
            loaded.multiplier = Math.clamp(loaded.multiplier,1,4);
            loaded.smaa = Math.clamp(loaded.smaa,0,2);
            loaded.cas = Math.clamp(loaded.cas,0,100);
            loaded.percent = Math.clamp(loaded.percent, 50, 100);
            loaded.sharpness = Math.clamp(loaded.sharpness, 0, 100);
            loaded.target = Math.clamp(loaded.target, 30, 360);
            current = loaded;
        } catch (Exception e) { LogUtils.getLogger().warn("Invalid Upshift config", e); }
    }

    public void save() {
        try {
            Files.createDirectories(FILE.getParent());
            Path tmp = FILE.resolveSibling("upshift-1.21.1.tmp");
            Files.writeString(tmp, JSON.toJson(this));
            Files.move(tmp, FILE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { LogUtils.getLogger().error("Upshift settings could not be saved", e); }
    }

    public int scale() { return mode == Mode.OFF || mode == Mode.TAA ? 100 : percent; }
    public boolean temporal() { return mode == Mode.TAA || mode == Mode.TAAU || mode == Mode.SGSR2; }
    public String label() { return mode == Mode.TAA ? "Native TAA" : mode.name(); }
}

package dev.upshift.legacy;
import dev.upshift.setup.BenchPlan;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import java.util.Locale;

public final class SetupScreen extends Screen {
    private static boolean offered;
    private static final int CYAN = 0xff33d8ff, PURPLE = 0xffb978ff, MUTED = 0xffb7c1d6;
    private int priority = 1, cx, top;
    private boolean world, sixty, results;
    private Wizard run;
    private final int refresh;

    public SetupScreen() {
        super(tr("title"));
        offered = true;
        int hz = Minecraft.getInstance().getWindow().getRefreshRate();
        refresh = hz > 0 ? hz : 60;
    }

    private static Component tr(String id, Object... args) {
        return Labels.text("upshift.setup." + id, args);
    }

    public static void firstVisit(Minecraft mc) {
        if (offered || Settings.get().wizardCompleted || mc.level == null || mc.player == null
                || mc.player.tickCount < 40 || mc.getOverlay() != null || mc.screen != null
                || !mc.player.isAlive() || WorldPass.inVR() || Minecraft.useShaderTransparency() || WorldPass.failed()) return;
        mc.setScreen(new SetupScreen());
    }

    @Override public boolean isPauseScreen() { return run == null || results; }
    @Override public void renderBackground(GuiGraphics graphics, int x, int y, float dt) {}
    @Override public void removed() {
        if (run != null) run.restore();
        super.removed();
    }
    @Override public void onClose() {
        if (run != null) run.restore();
        minecraft.setScreen(null);
    }

    private void button(int x, int y, int w, Component label, Runnable action) {
        addRenderableWidget(Button.builder(label, b -> action.run()).bounds(x, y, w, 20).build());
    }

    @Override protected void init() {
        cx = width / 2;
        top = (height - 208) / 2;
        int left = cx - 138;
        if (run == null) {
            button(left, top+51, 276, tr("priority"+priority), () -> { priority=(priority+1)%3; rebuildWidgets(); });
            button(left, top+88, 276, sixty ? tr("sixty") : tr("monitor",refresh), () -> {sixty=!sixty; rebuildWidgets();});
            button(left, top+125, 276, tr(world ? "smart" : "graphics"), () -> {world=!world; rebuildWidgets();});
            button(left, top+176, 175, tr("start"), this::begin);
            button(cx+42, top+176, 96, tr("skip"), () -> {
                Settings.get().wizardCompleted = true;
                Settings.get().save();
                onClose();
            });
        } else if (results) {
            if (run.winner != null) button(left, top+176, 175, tr("apply"), () -> {run.apply(world); onClose();});
            else button(left, top+176, 175, tr("retry"), () -> {run=null; results=false; rebuildWidgets();});
            button(cx+42, top+176, 96, Component.translatable("gui.cancel"), this::onClose);
        }
    }

    private void begin() {
        run = new Wizard(BenchPlan.Priority.values()[priority], sixty ? 60 : refresh);
        rebuildWidgets();
        run.begin();
    }

    @Override public void tick() {
        if (minecraft.level == null || minecraft.player == null || !minecraft.player.isAlive()) {
            onClose();
            return;
        }
        if (run != null && !results && (run.aborted || run.winner != null)) {
            results = true;
            rebuildWidgets();
        }
    }

    private static String label(int scale) {
        return switch (scale) {
            case 0 -> "Native";
            case 100 -> "Native TAA 100%";
            default -> "TAAU " + scale + "%";
        };
    }

    private void metric(GuiGraphics g, int x, int y, BenchPlan.Result r, int color) {
        g.fill(x-67,y,x+67,y+59,0xff192033);
        g.fill(x-67,y,x+67,y+2,color);
        g.drawCenteredString(font,label(r.scale()),x,y+8,color);
        g.drawCenteredString(font,format("%.1f FPS",r.fps()),x,y+21,-1);
        g.drawCenteredString(font,format("%.2f ms",r.ms()),x,y+33,-1);
        g.drawCenteredString(font,format("P95  %.2f ms",r.p95()),x,y+45,MUTED);
    }

    private static String format(String pattern, Object... values) {
        return String.format(Locale.ROOT, pattern, values);
    }

    @Override public void render(GuiGraphics g, int x, int mouseY, float dt) {
        if (run != null && !results) {
            int y = height - 57;
            g.fill(cx-148,y,cx+148,y+52,0xe90e1020);
            g.drawCenteredString(font,tr("phase"+Math.min(run.phase,3),label(run.scale)),cx,y+6,CYAN);
            double ms = run.liveMs;
            g.drawCenteredString(font,ms > 0 ? format("%.0f FPS   %.2f ms   ·   ESC",1000/ms,ms) : "…",cx,y+20,-1);
            g.fill(cx-136,y+37,cx+136,y+42,0xff333349);
            g.fill(cx-136,y+37,cx-136+(int)(272*run.progress()),y+42,PURPLE);
            return;
        }
        g.fill(0,0,width,height,0x77040710);
        g.fill(cx-150,top,cx+150,top+208,0xf50e1020);
        g.fill(cx-150,top,cx,top+2,PURPLE);
        g.fill(cx,top,cx+150,top+2,CYAN);
        g.drawCenteredString(font,"UpShift   /   OpenGL",cx,top+9,CYAN);
        g.drawCenteredString(font,results ? tr("results") : title,cx,top+23,-1);
        if (!results) {
            g.drawCenteredString(font,tr("q1"),cx,top+40,MUTED);
            g.drawCenteredString(font,tr("q2"),cx,top+77,MUTED);
            g.drawCenteredString(font,tr("q3"),cx,top+114,MUTED);
            g.drawCenteredString(font,tr("notice"),cx,top+155,PURPLE);
        } else if (run.winner==null) {
            g.drawCenteredString(font,tr("failed"),cx,top+86,PURPLE);
            g.drawCenteredString(font,tr("unchanged"),cx,top+104,MUTED);
        } else {
            metric(g,cx-71,top+44,run.base,MUTED);
            metric(g,cx+71,top+44,run.winner,CYAN);
            g.drawCenteredString(font,tr(run.bottleneck(),run.hz),cx,top+113,PURPLE);
            g.drawCenteredString(font,tr("fixed"),cx,top+129,MUTED);
            g.drawCenteredString(font,tr(!world ? "keep" : priority==2 ? "aggressive" : "normal"),cx,top+143,-1);
            if (world) g.drawCenteredString(font,tr("before"),cx,top+158,MUTED);
        }
        super.render(g,x,mouseY,dt);
    }
}
package dev.upshift.legacy;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class SettingsScreen extends Screen {
    private final Settings cfg=Settings.get();
    private boolean vr, extra;
    private int preset;
    private int cx, top;

    public SettingsScreen() { super(Component.literal("UpShift")); }

    private static Component tr(String id,Object... args) {
        return Labels.text("upshift.menu."+id,args);
    }
    private static Component state(boolean on) {return Component.translatable(on?"options.on":"options.off");}
    private Button row(int i,Component message,Runnable click) {
        return addRenderableWidget(Button.builder(message,b->{
            click.run();
            cfg.save();
            WorldPass.reset();
            if(minecraft.screen==this) rebuildWidgets();
        }).bounds(cx-138,top+30+i*22,276,20).build());
    }
    @Override protected void init(){
        cx=width/2;
        top=(height-236)/2;
        Stereo bridge=WorldPass.stereo;
        if(vr && bridge!=null) {
            for(int i=0;i<5;i++){
                final int item=i;
                String value=bridge.value(i);
                row(i,tr("vr"+i, switch(value){
                    case "true" -> state(true);
                    case "false" -> state(false);
                    default -> value;
                }),()->bridge.cycle(item));
            }
        } else if(extra){
            row(0,tr("ai",state(cfg.throttleAi)),()->cfg.throttleAi=!cfg.throttleAi);
            row(1,tr("cache",state(cfg.cacheWidths)),()->cfg.cacheWidths=!cfg.cacheWidths);
            row(2,tr("anim",cfg.animationInterval),()->cfg.animationInterval=cfg.animationInterval%4+1);
            row(3,tr("smaa",switch(cfg.smaa){case 1->"1x";case 2->"T2x";default->state(false);}),
                    ()->cfg.smaa=(cfg.smaa+1)%3).active=!cfg.temporal();
            row(4,tr("cas",cfg.cas),()->cfg.cas=cfg.cas>=100?0:Math.min(100,cfg.cas+5));
            row(5,tr("fg",cfg.multiplier==1?state(false):cfg.multiplier+"x"),
                    ()->cfg.multiplier=cfg.multiplier%4+1).active=!WorldPass.inVR();
            row(6,tr("profile",Labels.text("upshift.setup.priority"+preset)),()->{
                cfg.preset(preset);
                preset=(preset+1)%3;
            });
        } else {
            row(0,tr("mode",cfg.label()),()->{
                var modes=Settings.Mode.values();
                cfg.mode=modes[(cfg.mode.ordinal()+1)%modes.length];
                cfg.paused=false;
            });
            boolean scalable=cfg.mode!=Settings.Mode.OFF && cfg.mode!=Settings.Mode.TAA;
            row(1,tr("scale",cfg.scale()),()->{cfg.dynamic=false;cfg.percent=switch(cfg.percent){
                case 50->59; case 59->67; case 67->77; case 77->85; case 85->100; default->50;
            };}).active=scalable;
            row(2,tr("sharp",cfg.sharpness),()->cfg.sharpness=(cfg.sharpness+5)>100?0:cfg.sharpness+5)
                .active=cfg.mode!=Settings.Mode.OFF;
            row(3,tr("dynamic",cfg.dynamic?cfg.target+" FPS":state(false)),()->{
                if(!cfg.dynamic){ cfg.dynamic=true; cfg.target=45; }
                else if(cfg.target>=144) cfg.dynamic=false;
                else cfg.target=switch(cfg.target){case 45->60; case 60->90; case 90->120;default->144;};
            }).active=scalable && !WorldPass.inVR();
            row(4,tr("world",state(cfg.world)),()->cfg.world=!cfg.world);
            row(5,tr("hud",state(cfg.overlay)),()->cfg.overlay=!cfg.overlay);
            row(6,Labels.text("upshift.setup.menu"),()->minecraft.setScreen(new SetupScreen()))
                .active=!WorldPass.inVR() && !Minecraft.useShaderTransparency() && !WorldPass.failed();
        }
        if(vr || extra) row(7,Component.translatable("gui.back"),()->{vr=false;extra=false;});
        else {
            Button more=row(7,tr("extra"),()->extra=true);
            if(bridge!=null){
                more.setWidth(136);
                Button headset=row(7,tr("vr"),()->vr=true);
                headset.setWidth(136);
                headset.setX(cx+2);
            }
        }
        row(8,Component.translatable("gui.done"),this::onClose);
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float dt){}
    @Override public void render(GuiGraphics g,int x,int y,float dt) {
        g.fill(cx-150,top,cx+150,top+236,0xf50e1020);
        g.fill(cx-150,top,cx,top+2,0xffb978ff);
        g.fill(cx,top,cx+150,top+2,0xff33d8ff);
        g.drawCenteredString(font,WorldPass.failed()?tr("failed"):Minecraft.useShaderTransparency()?tr("fabulous"):
            cfg.paused?tr("paused"):Component.literal(vr?"UpShift   /   VR":"UpShift   /   1.21.1"),cx,top+11,0xff33d8ff);
        super.render(g,x,y,dt);
    }
}

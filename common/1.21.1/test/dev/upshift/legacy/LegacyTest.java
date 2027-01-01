package dev.upshift.legacy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LegacyTest {
    @Test void nativeModesIgnoreSavedScale() {
        var cfg = new Settings();
        cfg.percent=50;
        cfg.mode=Settings.Mode.TAA;
        assertEquals(100,cfg.scale());
        assertTrue(cfg.temporal());
        cfg.mode=Settings.Mode.OFF;
        assertEquals(100,cfg.scale());
        assertFalse(cfg.temporal());
        for(var mode:Settings.Mode.values()){
            if(mode==Settings.Mode.OFF || mode==Settings.Mode.TAA)continue;
            cfg.mode=mode;
            assertEquals(50,cfg.scale());
        }
    }

    @Test void presetsDoNotEnableInterpolation() {
        var cfg=new Settings();
        for(int i=0;i<3;i++){
            cfg.multiplier=4;
            cfg.preset(i);
            assertEquals(1,cfg.multiplier);
            assertEquals(new int[]{100,67,59}[i],cfg.scale());
        }
    }

    @Test void shaderResourcesMatchTheCoreProfile() throws Exception {
        for(String pass:new String[]{"copy","temporal","easu","rcas","nis","interpolate","motion",
                "sgsr1","sgsr2_convert","sgsr2_upscale","cas","smaa_edge","smaa_blend","smaa_weights","smaa_resolve"}){
            try(var stream=getClass().getResourceAsStream("/assets/upshift/shaders/"+pass+".fsh")){
                assertNotNull(stream,pass);
                String source=new String(stream.readAllBytes(),StandardCharsets.UTF_8);
                assertTrue(source.startsWith("#version 150"),pass);
                assertFalse(source.contains("gl_GlobalInvocationID") || source.contains("rw_result"),pass);
                assertTrue(source.contains("void main("),pass);
            }
        }
        try(var stream=getClass().getResourceAsStream("/assets/upshift/shaders/sgsr2_convert.fsh")){
            assertFalse(new String(stream.readAllBytes(),StandardCharsets.UTF_8).contains("1.0 - textureGather"));
        }
    }
}

package dev.upshift.legacy.vr;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = "upshift_vr", dist = Dist.CLIENT)
public final class VrClient {
    public VrClient() {
        ViveBridge.install();
    }
}

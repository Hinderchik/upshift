package dev.upshift.legacy;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;

@Mod(value = "upshift", dist = Dist.CLIENT)
public final class Client {
    public Client() {
        Settings.load();
    }
}

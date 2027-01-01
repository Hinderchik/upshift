package dev.upshift.legacy.vr;

import net.fabricmc.api.ClientModInitializer;

public final class VrClient implements ClientModInitializer {
    @Override public void onInitializeClient() {
        ViveBridge.install();
    }
}

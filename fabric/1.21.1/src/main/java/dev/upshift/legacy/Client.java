package dev.upshift.legacy;

import net.fabricmc.api.ClientModInitializer;

public final class Client implements ClientModInitializer {
    @Override public void onInitializeClient() {
        Settings.load();
    }
}

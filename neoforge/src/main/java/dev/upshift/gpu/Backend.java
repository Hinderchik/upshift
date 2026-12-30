package dev.upshift.gpu;

import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.Locale;

public enum Backend {
    VULKAN("Vulkan"),
    NONE("Vulkan inactive");

    private final String label;

    private Backend(String label) {
        this.label = label;
    }

    public String label() {
        return this.label;
    }

    public static Backend current() {
        GpuDevice device = RenderSystem.tryGetDevice();
        if (device == null) {
            return NONE;
        }
        try {
            DeviceInfo info = device.getDeviceInfo();
            if (info == null) {
                return NONE;
            }
            String name = info.backendName();
            if (name == null) {
                return NONE;
            }
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.contains("vulkan")) {
                return VULKAN;
            }
            return NONE;
        }
        catch (Throwable t) {
            return NONE;
        }
    }
}

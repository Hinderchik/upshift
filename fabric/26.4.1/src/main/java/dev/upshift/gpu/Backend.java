package dev.upshift.gpu;

import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;

import java.util.Locale;

public enum Backend {
    VULKAN("Vulkan"),
    OPENGL("OpenGL"),
    NONE("Vulkan inactive");

    private final String label;

    private Backend(String label) {
        this.label = label;
    }

    public String label() {
        return this.label;
    }

    // Publish the identity and result together, including on device replacement.
    private record DeviceBackend(GpuDevice device, Backend backend) {}
    private static volatile DeviceBackend cached;

    public static Backend current() {
        GpuDevice device = RenderSystem.tryGetDevice();
        if (device == null) {
            cached = null;
            return NONE;
        }
        DeviceBackend entry = cached;
        if (entry != null && entry.device() == device) return entry.backend();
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
            Backend backend = lower.contains("vulkan") ? VULKAN : lower.contains("opengl") ? OPENGL : NONE;
            cached = new DeviceBackend(device, backend);
            return backend;
        }
        catch (Throwable t) {
            return NONE;
        }
    }
}

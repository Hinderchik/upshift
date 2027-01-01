package dev.upshift.gpu;

import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.upshift.config.FrameGen;
import dev.upshift.config.Upscaler;
import dev.upshift.gpu.Backend;
import dev.upshift.gpu.CapabilityReport;
import dev.upshift.gpu.GpuProfile;
import dev.upshift.gpu.NativeLibraries;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class Capabilities {
    private static volatile CapabilityReport cached;

    private Capabilities() {
    }

    public static CapabilityReport report() {
        CapabilityReport local = cached;
        if (local == null || local.backend() != Backend.current()) {
            cached = local = Capabilities.probe();
        }
        return local;
    }

    public static void invalidate() {
        cached = null;
    }

    private static CapabilityReport probe() {
        Backend backend = Backend.current();
        GpuDevice device = RenderSystem.tryGetDevice();
        DeviceInfo info = device == null ? null : Capabilities.safeInfo(device);
        String deviceName = info == null ? "unknown" : Capabilities.safe(() -> ((DeviceInfo)info).name(), "unknown");
        String vendor = info == null ? "unknown" : Capabilities.safe(() -> ((DeviceInfo)info).vendorName(), "unknown");
        String driver = info == null ? "unknown" : Capabilities.safe(() -> ((DeviceInfo)info).driverInfo(), "unknown");
        boolean windows = NativeLibraries.isWindows();
        boolean linux = NativeLibraries.isLinux();
        GpuProfile gpu = GpuProfile.detect(deviceName, vendor, linux, windows);
        boolean vulkan = backend == Backend.VULKAN;
        var upscalers = new ArrayList<CapabilityReport.Row<Upscaler>>();
        var frameGens = new ArrayList<CapabilityReport.Row<FrameGen>>();
        var state = vulkan ? CapabilityReport.State.READY : CapabilityReport.State.BLOCKED;
        upscalers.add(new CapabilityReport.Row<>(Upscaler.OFF, CapabilityReport.State.READY, "Native resolution"));
        for (var option : Upscaler.values()) {
            if (option.isImplementedHere()) {
                boolean ready = vulkan || (backend == Backend.OPENGL && option == Upscaler.TAA);
                upscalers.add(new CapabilityReport.Row<>(option, ready ? CapabilityReport.State.READY : CapabilityReport.State.BLOCKED, ready
                    ? option.id() + " via Minecraft " + backend.label() : "Select Vulkan and restart Minecraft"));
            }
        }
        frameGens.add(new CapabilityReport.Row<>(FrameGen.OFF, CapabilityReport.State.READY, "Native frames"));
        frameGens.add(new CapabilityReport.Row<>(FrameGen.INTERNAL, state, vulkan
            ? "Vulkan interpolation using world depth and motion" : "Select Vulkan and restart Minecraft"));
        return new CapabilityReport(gpu, backend, deviceName, vendor, driver, List.copyOf(upscalers), List.copyOf(frameGens));
    }

    private static DeviceInfo safeInfo(GpuDevice device) {
        try {
            return device.getDeviceInfo();
        }
        catch (Throwable t) {
            return null;
        }
    }

    private static String safe(Supplier<String> supplier, String fallback) {
        try {
            String value = supplier.get();
            return value == null || value.isBlank() ? fallback : value;
        }
        catch (Throwable t) {
            return fallback;
        }
    }
}

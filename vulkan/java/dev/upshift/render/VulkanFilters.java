package dev.upshift.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.*;
import dev.upshift.config.Upscaler;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import java.nio.*;
import java.util.*;
import static com.mojang.renderpearl.api.GpuFormat.*;

/** Owns one resolution-dependent working set for the selected effect chain. */
final class VulkanFilters implements AutoCloseable {
    private final Map<String,GpuTexture> images = new HashMap<>();
    private final Map<String,GpuTextureView> views = new HashMap<>();
    private final Map<String,byte[]> tables = new HashMap<>();
    private ComputeGraph gpu;
    private Upscaler mode;
    private int aa, w, h, outW, outH, frame;
    private long lastTime;
    private float oldJx, oldJy, jx, jy, tanX, tanY, depthA, depthB, delta;
    private boolean cas;

    void configure(Upscaler next, int antiAliasing, boolean sharpen, int width, int height,
                   int displayWidth, int displayHeight, boolean cut, Matrix4f projection, float x, float y) {
        if (next != mode || aa != antiAliasing || cas != sharpen || w != width || h != height
                || outW != displayWidth || outH != displayHeight || cut) {
            releaseImages();
            mode = next;
            aa = antiAliasing;
            cas = sharpen;
            w = width;
            h = height;
            outW = displayWidth;
            outH = displayHeight;
        }
        oldJx = frame == 0 ? x * w : jx;
        oldJy = frame == 0 ? y * h : jy;
        jx = x * w;
        jy = y * h;
        tanX = 1f / Math.abs(projection.m00());
        tanY = 1f / Math.abs(projection.m11());
        depthA = -Math.max(1e-7f, projection.m22());
        depthB = projection.m32();
        long now = System.nanoTime();
        delta = frame == 0 ? 1f / 60 : Math.clamp((now - lastTime) * 1e-9f, 0.001f, 1f);
        lastTime = now;
    }

    private GpuTextureView image(String key, GpuFormat format, int width, int height) {
        return image(key, format, width, height, 1);
    }

    private GpuTextureView image(String key, GpuFormat format, int width, int height, int levels) {
        if (views.containsKey(key)) return views.get(key);
        var device = RenderSystem.getDevice();
        var texture = device.createTexture("upshift/storage/" + key,
            GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_RENDER_ATTACHMENT,
            format, width, height, 1, levels);
        images.put(key, texture);
        var view = device.createTextureView(texture);
        views.put(key, view);
        device.createCommandEncoder().clearColorTexture(texture, new Vector4f());
        return view;
    }

    private GpuTextureView lut(String key, GpuFormat format, int width, int height) {
        if (views.containsKey(key)) return views.get(key);
        byte[] bytes = tables.computeIfAbsent(key, name -> {
            if (!name.equals("lanczos")) return ComputeGraph.resource(name + ".bin");
            ByteBuffer data = ByteBuffer.allocate(256).order(ByteOrder.LITTLE_ENDIAN);
            for (int i = 0; i < 128; i++) {
                double x = 2 * Math.PI * i / 127;
                double value = i == 0 ? 1 : 2 * Math.sin(x) * Math.sin(x * 0.5) / (x * x);
                data.putShort((short) Math.round(value * 32767));
            }
            return data.array();
        });
        var device = RenderSystem.getDevice();
        var texture = device.createTexture("upshift/lut/" + key, GpuTexture.USAGE_TEXTURE_BINDING |
            GpuTexture.USAGE_COPY_DST, format, width, height, 1, 1);
        images.put(key, texture);
        var view = device.createTextureView(texture);
        views.put(key, view);
        ByteBuffer data = MemoryUtil.memAlloc(bytes.length);
        try {
            device.createCommandEncoder().writeToTexture(texture, data.put(bytes).flip(), 0, 0, 0, 0, width, height);
        } finally { MemoryUtil.memFree(data); }
        return view;
    }

    private static int groups(int n, int size) { return (n + size - 1) / size; }

    private void run(String pass, int width, int height, int block) {
        gpu.dispatch(pass, groups(width, block), groups(height, block));
    }

    private GpuTextureView filter(String pass, GpuTextureView target, Object... pairs) {
        gpu.bind("rw_result", target);
        for (int i = 0; i < pairs.length; i += 2)
            gpu.bind((String) pairs[i], (GpuTextureView) pairs[i+1]);
        run(pass, target.texture().getWidth(0), target.texture().getHeight(0), 8);
        return target;
    }

    private void controls(int width, int height, float sharpness) {
        try (var stack = MemoryStack.stackPush()) {
            gpu.params("cb", stack.malloc(32)
                .putFloat(1f / width).putFloat(1f / height).putFloat(width).putFloat(height)
                .putFloat(aa == 2 ? 1 + (frame & 1) : 0).putFloat(frame == 0 ? 0 : 1)
                .putFloat(sharpness).putFloat(0).flip());
        }
    }

    GpuTextureView process(GpuTextureView color, GpuTextureView depth, GpuTextureView motion, float sharpness) {
        if (gpu == null) gpu = new ComputeGraph();
        try {
            if (aa != 0) color = smaa(color, motion);
            var result = switch (mode) {
                case SGSR1 -> {
                    controls(w,h,0);
                    yield filter("sgsr1", image("sgsr", RGBA8_UNORM,outW,outH), "ps0",color);
                }
                case SGSR2 -> sgsr2(color, depth, motion);
                case FSR2, FSR31 -> fidelity(color, depth, motion, sharpness);
                default -> color;
            };
            frame++;
            return result;
        } finally { gpu.finish(); }
    }

    GpuTextureView sharpen(GpuTextureView color, float strength) {
        if (gpu == null) gpu = new ComputeGraph();
        try {
            controls(outW, outH, strength);
            return filter("cas", image("cas",RGBA8_UNORM,outW,outH), "Color",color);
        } finally { gpu.finish(); }
    }

    private GpuTextureView smaa(GpuTextureView color, GpuTextureView motion) {
        controls(w,h,0);
        var edges = filter("smaa/edge",image("edges",RGBA8_UNORM,w,h),"Color",color);
        var weights = filter("smaa/weights", image("weights",RGBA8_UNORM,w,h),
            "Edges",edges,"Area",lut("smaa/Area",RG8_UNORM,160,560),"Search",lut("smaa/Search",R8_UNORM,64,16));
        var blend = filter("smaa/blend",image("blend",RGBA8_UNORM,w,h),
            "Color",color,"Weights",weights,"Motion", motion != null ? motion : color);
        if (aa == 1) return blend;
        return filter("smaa/resolve",image("smaa" + (frame & 1),RGBA8_UNORM,w,h),
            "Color",blend,"History",image("smaa" + ((frame & 1)^1),RGBA8_UNORM,w,h),"Motion",motion);
    }

    private GpuTextureView sgsr2(GpuTextureView color, GpuTextureView depth, GpuTextureView motion) {
        try (var stack = MemoryStack.stackPush()) {
            ByteBuffer b = stack.calloc(128);
            float ratio = (float)outW / w;
            b.position(64).putFloat(w).putFloat(h).putFloat(outW).putFloat(outH)
                .putFloat(1f/w).putFloat(1f/h).putFloat(1f/outW).putFloat(1f/outH)
                .putFloat(jx).putFloat(jy).putFloat(Math.min(1.99f,ratio)).putFloat(ratio)
                .putFloat(2 * (float)Math.atan(tanX)).putFloat(0.1f).putFloat(frame == 0 ? 1 : 0).putInt(0);
            gpu.params("cb", b.flip());
        }
        var converted = filter("sgsr2/convert",image("convert",RGBA16_FLOAT,w,h),
            "InputDepth",depth,"InputVelocity",motion);
        return filter("sgsr2/upscale",image("sgsr" + (frame & 1),RGBA16_FLOAT,outW,outH),
            "PrevOutput",image("sgsr" + ((frame & 1)^1),RGBA16_FLOAT,outW,outH),
            "MotionDepthClipAlphaBuffer",converted,"InputColor",color);
    }

    private GpuTextureView pair(String name, GpuFormat format, int width, int height) {
        var current = image(name + (frame & 1),format,width,height);
        gpu.bind("r_" + name,image(name + ((frame & 1)^1),format,width,height));
        gpu.bind("rw_" + name,current);
        return current;
    }

    private GpuTextureView field(String name, GpuFormat format, int width, int height) {
        var value = image(name,format,width,height);
        gpu.bind("r_" + name,value);
        gpu.bind("rw_" + name,value);
        return value;
    }

    private void constants(boolean three, float sharpness) {
        try (var stack = MemoryStack.stackPush()) {
            ByteBuffer b = stack.calloc(three ? 160 : 128);
            b.putInt(w).putInt(h).putInt(w).putInt(h).putInt(outW).putInt(outH);
            if (three) b.putInt(outW).putInt(outH).putInt(w).putInt(h).putInt(outW).putInt(outH);
            else b.putInt(w).putInt(h).putInt(w/32).putInt(h/32).putInt(4).putInt(frame);
            b.putFloat(depthA).putFloat(depthB).putFloat(tanX).putFloat(tanY).putFloat(jx).putFloat(jy);
            if (three) b.putFloat(oldJx).putFloat(oldJy);
            b.putFloat(1).putFloat(1).putFloat((float)w/outW).putFloat((float)h/outH).putLong(0);
            if (!three) b.putFloat(1).putFloat(1);
            b.putFloat(tanX).putFloat(8).putFloat(delta).putFloat(1).putFloat(1);
            if (three) b.putFloat(frame).putFloat(1).putFloat(1).putFloat(1).putFloat(1f/3).putFloat(-1f/3);
            gpu.params(three ? "cbFSR3Upscaler" : "cbFSR2",b.rewind());
            gpu.params("cbRCAS",stack.calloc(16).putFloat(0,(float)Math.pow(2,-sharpness)));
            int mips = Math.min(12,31 - Integer.numberOfLeadingZeros(Math.max(w,h)));
            gpu.params("cbSPD",stack.calloc(32).putInt(mips).putInt(groups(w,64)*groups(h,64))
                .putLong(0).putInt(w).putInt(h).rewind());
        }
    }

    private GpuTextureView fidelity(GpuTextureView color, GpuTextureView depth, GpuTextureView motion, float sharpness) {
        boolean three = mode == Upscaler.FSR31;
        constants(three, sharpness);
        int halfW = Math.max(1,w/2), halfH = Math.max(1,h/2);
        int levels = Math.min(6, 32 - Integer.numberOfLeadingZeros(Math.max(halfW,halfH)));
        var pyramid = image("pyramid",RGBA16_FLOAT,halfW,halfH,levels);
        for (int i = 0; i < 6; i++) {
            int mip = i;
            var view = i < levels ? views.computeIfAbsent("mip" + i,
                key -> RenderSystem.getDevice().createTextureView(pyramid.texture(),mip,1))
                : image("tail" + i,RGBA16_FLOAT,1,1);
            gpu.bind("rw_spd_mip" + i,view);
            if (i == 4) gpu.bind("rw_img_mip_shading_change",view);
            if (i == 5) gpu.bind("rw_img_mip_5",view);
        }
        gpu.bind("r_spd_mips",pyramid);
        gpu.bind("r_imgMips",pyramid);
        gpu.bind("r_input_color_jittered",color);
        gpu.bind("r_input_depth",depth);
        gpu.bind("r_input_motion_vectors",motion);
        gpu.bind("r_lanczos_lut",lut("lanczos",R16_SNORM,128,1));
        var empty = image("mask",RGBA8_UNORM,w,h);
        gpu.bind("r_reactive_mask",empty);
        gpu.bind("r_transparency_and_composition_mask",empty);
        // Input is already tone-mapped SDR. FidelityFX treats a zero exposure as unity.
        gpu.bind("r_input_exposure",image("exposure",RGBA16_FLOAT,1,1));
        field("spd_global_atomic",R32_UINT,1,1);
        field("reconstructed_previous_nearest_depth",R32_UINT,w,h);
        field("new_locks",RGBA8_UNORM,outW,outH);
        field("dilated_reactive_masks",RGBA8_UNORM,w,h);
        pair("luma_history",RGBA8_UNORM,three ? w : outW,three ? h : outH);
        var internal = pair("internal_upscaled_color",RGBA16_FLOAT,outW,outH);
        var output = field("upscaled_output",RGBA8_UNORM,outW,outH);
        gpu.bind("r_rcas_input",internal);
        if (three) {
            var luma = pair("current_luma",RGBA16_FLOAT,w,h);
            gpu.bind("r_previous_luma",views.get("current_luma" + ((frame & 1)^1)));
            gpu.bind("r_current_luma",luma);
            field("dilated_depth",R32_FLOAT,w,h);
            field("dilated_motion_vectors",RGBA16_FLOAT,w,h);
            field("farthest_depth",RGBA16_FLOAT,w,h);
            field("farthest_depth_mip1",RGBA16_FLOAT,halfW,halfH);
            field("shading_change",RGBA8_UNORM,halfW,halfH);
            field("luma_instability",RGBA16_FLOAT,w,h);
            field("frame_info",RGBA32_FLOAT,1,1);
            pair("accumulation",RGBA8_UNORM,w,h);
            run("fsr3/prepare_inputs",w,h,8);
            run("fsr3/luma_pyramid",w,h,64);
            run("fsr3/shading_change_pyramid",w,h,64);
            run("fsr3/shading_change",halfW,halfH,8);
            run("fsr3/prepare_reactivity",w,h,8);
            run("fsr3/luma_instability",w,h,8);
            run("fsr3/accumulate",outW,outH,8);
            run("fsr3/rcas",outW,outH,16);
        } else {
            gpu.bind("r_upsample_maximum_bias_lut",lut("fsr2/bias",R16_SNORM,16,16));
            var dilated = pair("dilated_motion_vectors",RGBA16_FLOAT,w,h);
            gpu.bind("r_previous_dilated_motion_vectors",views.get("dilated_motion_vectors" + ((frame & 1)^1)));
            gpu.bind("r_dilated_motion_vectors",dilated);
            field("dilatedDepth",RGBA16_FLOAT,w,h);
            field("lock_input_luma",RGBA16_FLOAT,w,h);
            field("prepared_input_color",RGBA16_FLOAT,w,h);
            field("auto_exposure",RGBA16_FLOAT,1,1);
            pair("lock_status",RGBA16_FLOAT,outW,outH);
            run("fsr2/compute_luminance_pyramid",w,h,64);
            run("fsr2/reconstruct_previous_depth",w,h,8);
            run("fsr2/depth_clip",w,h,8);
            run("fsr2/lock",w,h,8);
            run("fsr2/accumulate",outW,outH,8);
            run("fsr2/rcas",outW,outH,16);
        }
        return output;
    }

    private void releaseImages() {
        views.values().forEach(GpuTextureView::close);
        views.clear();
        images.values().forEach(GpuTexture::close);
        images.clear();
        frame = 0;
    }

    @Override public void close() {
        releaseImages();
        if (gpu != null) gpu.close();
        gpu = null;
    }
}

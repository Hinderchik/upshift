package dev.upshift.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.textures.*;
import com.mojang.renderpearl.backend.vulkan.*;
import com.mojang.renderpearl.frontend.FrontendCommandEncoder;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.lwjgl.vulkan.*;
import java.io.*;
import java.nio.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

import static org.lwjgl.vulkan.VK10.*;

/** Compute commands are submitted in order by RenderPearl's graphics encoder. */
final class ComputeGraph implements AutoCloseable {
    private final Map<String, Pipeline> pipelines = new HashMap<>();
    private final Map<String, GpuBuffer> uniforms = new HashMap<>();
    private final Map<String, GpuBuffer> buffers = new HashMap<>();
    private final Map<String, GpuTextureView> textures = new HashMap<>();
    private final VulkanCommandEncoder encoder;
    private final VkDevice device;
    private final long linear, nearest;
    private final ArrayDeque<Long> available = new ArrayDeque<>();
    private boolean closed;
    private long pool;
    private VkCommandBuffer cmd;

    ComputeGraph() {
        var front = (FrontendCommandEncoder) RenderSystem.getDevice().createCommandEncoder();
        encoder = (VulkanCommandEncoder) front.backend();
        cmd = encoder.allocateAndBeginTransientCommandBuffer();
        device = cmd.getDevice();
        var cache = RenderSystem.getSamplerCache();
        linear = ((VulkanGpuSampler) cache.getClampToEdge(FilterMode.LINEAR)).vkSampler();
        nearest = ((VulkanGpuSampler) cache.getClampToEdge(FilterMode.NEAREST)).vkSampler();
    }

    private static void check(int result, String operation) {
        if (result != VK_SUCCESS) throw new IllegalStateException(operation + " returned VkResult " + result);
    }

    static byte[] resource(String path) {
        try (var stream = ComputeGraph.class.getResourceAsStream("/assets/upshift/" + path)) {
            if (stream == null) throw new FileNotFoundException(path);
            return stream.readAllBytes();
        } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static int type(String name) {
        if (name.startsWith("cb")) return VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER;
        if (name.startsWith("s_")) return VK_DESCRIPTOR_TYPE_SAMPLER;
        if (name.startsWith("rw_")) return VK_DESCRIPTOR_TYPE_STORAGE_IMAGE;
        if (name.startsWith("r_")) return VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE;
        return VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER;
    }

    private record Binding(int slot, String name, int type) {}
    private record Pipeline(long descriptors, long layout, long handle, List<Binding> bindings) {}

    private Pipeline compile(String id) {
        String base = "compute/" + id;
        var bindings = new ArrayList<Binding>();
        for (String line : new String(resource(base + ".bindings"), StandardCharsets.UTF_8).lines().toList()) {
            String[] parts = line.split(" ");
            bindings.add(new Binding(Integer.parseInt(parts[0]), parts[1], type(parts[1])));
        }
        byte[] binary = resource(base + ".spv");
        ByteBuffer code = MemoryUtil.memAlloc(binary.length);
        long module = 0, descriptors = 0, layout = 0;
        try (var stack = MemoryStack.stackPush()) {
            var ptr = stack.mallocLong(1);
            var shader = VkShaderModuleCreateInfo.calloc(stack).sType$Default().pCode(code.put(binary).flip());
            check(vkCreateShaderModule(device, shader, null, ptr), id);
            module = ptr.get(0);
            var entries = VkDescriptorSetLayoutBinding.calloc(bindings.size(), stack);
            for (int i = 0; i < bindings.size(); i++) {
                var b = bindings.get(i);
                entries.get(i).binding(b.slot).descriptorCount(1).descriptorType(b.type).stageFlags(VK_SHADER_STAGE_COMPUTE_BIT);
            }
            check(vkCreateDescriptorSetLayout(device, VkDescriptorSetLayoutCreateInfo.calloc(stack)
                .sType$Default().pBindings(entries), null, ptr), id);
            descriptors = ptr.get(0);
            check(vkCreatePipelineLayout(device, VkPipelineLayoutCreateInfo.calloc(stack)
                .sType$Default().pSetLayouts(stack.longs(descriptors)), null, ptr), id);
            layout = ptr.get(0);
            var pipeline = VkComputePipelineCreateInfo.calloc(1, stack).sType$Default().layout(layout);
            pipeline.stage().sType$Default().module(module).stage(VK_SHADER_STAGE_COMPUTE_BIT).pName(stack.UTF8("main"));
            check(vkCreateComputePipelines(device, VK_NULL_HANDLE, pipeline, null, ptr), id);
            return new Pipeline(descriptors, layout, ptr.get(0), bindings);
        } catch (RuntimeException e) {
            if (layout != 0) vkDestroyPipelineLayout(device, layout, null);
            if (descriptors != 0) vkDestroyDescriptorSetLayout(device, descriptors, null);
            throw e;
        } finally {
            if (module != 0) vkDestroyShaderModule(device, module, null);
            MemoryUtil.memFree(code);
        }
    }

    private long acquirePool(MemoryStack stack) {
        if (!available.isEmpty()) return available.removeFirst();
        int[] types = {VK_DESCRIPTOR_TYPE_SAMPLER, VK_DESCRIPTOR_TYPE_SAMPLED_IMAGE,
            VK_DESCRIPTOR_TYPE_STORAGE_IMAGE, VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER, VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER};
        var sizes = VkDescriptorPoolSize.calloc(types.length, stack);
        for (int i = 0; i < types.length; i++) sizes.get(i).type(types[i]).descriptorCount(192);
        var ptr = stack.mallocLong(1);
        check(vkCreateDescriptorPool(device, VkDescriptorPoolCreateInfo.calloc(stack)
            .sType$Default().maxSets(24).pPoolSizes(sizes), null, ptr), "compute descriptors");
        return ptr.get(0);
    }

    void bind(String name, GpuTextureView view) { textures.put(name, view); }

    void params(String name, ByteBuffer bytes) {
        int length = bytes.remaining();
        // SGSR 2 and CAS both call their block cb, but have different layouts.
        // Keep both allocations when sharpening follows temporal reconstruction.
        var buffer = buffers.computeIfAbsent(name + "/" + length, key ->
            RenderSystem.getDevice().createBuffer(() -> "upshift/" + key,
                GpuBuffer.USAGE_COPY_DST | GpuBuffer.USAGE_UNIFORM, length));
        uniforms.put(name, buffer);
        encoder.writeToBuffer(buffer.slice(), bytes);
    }

    void dispatch(String id, int groupsX, int groupsY) {
        var p = pipelines.computeIfAbsent(id, this::compile);
        if (cmd == null) cmd = encoder.allocateAndBeginTransientCommandBuffer();
        try (var stack = MemoryStack.stackPush()) {
            if (pool == 0) pool = acquirePool(stack);
            var ptr = stack.mallocLong(1);
            check(vkAllocateDescriptorSets(device, VkDescriptorSetAllocateInfo.calloc(stack)
                .sType$Default().descriptorPool(pool).pSetLayouts(stack.longs(p.descriptors)), ptr), id);
            long set = ptr.get(0);
            var writes = VkWriteDescriptorSet.calloc(p.bindings.size(), stack);
            for (int i = 0; i < p.bindings.size(); i++) {
                Binding b = p.bindings.get(i);
                var write = writes.get(i).sType$Default().dstSet(set).dstBinding(b.slot)
                    .descriptorCount(1).descriptorType(b.type);
                if (b.type == VK_DESCRIPTOR_TYPE_UNIFORM_BUFFER) {
                    var buffer = (VulkanGpuBuffer) Objects.requireNonNull(uniforms.get(b.name), b.name);
                    write.pBufferInfo(VkDescriptorBufferInfo.calloc(1, stack).buffer(buffer.vkBuffer()).range(buffer.size()));
                } else {
                    var info = VkDescriptorImageInfo.calloc(1, stack);
                    if (b.type != VK_DESCRIPTOR_TYPE_SAMPLER) {
                        var view = (VulkanGpuTextureView) Objects.requireNonNull(textures.get(b.name), id + "/" + b.name);
                        info.imageView(view.vkImageView()).imageLayout(VK_IMAGE_LAYOUT_GENERAL);
                    }
                    if (b.type == VK_DESCRIPTOR_TYPE_SAMPLER || b.type == VK_DESCRIPTOR_TYPE_COMBINED_IMAGE_SAMPLER) {
                        info.sampler(switch (b.name) {
                            case "s_PointClamp", "InputDepth", "InputVelocity", "Search" -> nearest;
                            default -> linear;
                        });
                    }
                    write.pImageInfo(info);
                }
            }
            vkUpdateDescriptorSets(device, writes, null);
            // RenderPearl keeps sampled and storage images in GENERAL throughout the frame.
            VulkanCommandEncoder.memoryBarrier(cmd, stack);
            vkCmdBindPipeline(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, p.handle);
            vkCmdBindDescriptorSets(cmd, VK_PIPELINE_BIND_POINT_COMPUTE, p.layout, 0, ptr, null);
            vkCmdDispatch(cmd, groupsX, groupsY, 1);
        }
    }

    void finish() {
        if (cmd != null) {
            try (var stack = MemoryStack.stackPush()) { VulkanCommandEncoder.memoryBarrier(cmd, stack); }
            check(vkEndCommandBuffer(cmd), "upshift compute");
            encoder.execute(cmd);
            cmd = null;
        }
        textures.clear();
        if (pool == 0) return;
        long used = pool;
        pool = 0;
        // RenderPearl runs these callbacks only once the submission has retired.
        encoder.queueForDestroy(() -> {
            if (closed) vkDestroyDescriptorPool(device, used, null);
            else {
                check(vkResetDescriptorPool(device, used, 0), "reset upshift descriptors");
                available.addLast(used);
            }
        });
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        finish();
        buffers.values().forEach(GpuBuffer::close);
        for (long free : available) vkDestroyDescriptorPool(device, free, null);
        for (var p : pipelines.values()) encoder.queueForDestroy(() -> {
            vkDestroyPipeline(device, p.handle, null);
            vkDestroyPipelineLayout(device, p.layout, null);
            vkDestroyDescriptorSetLayout(device, p.descriptors, null);
        });
    }
}

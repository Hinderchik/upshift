package dev.upshift.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.renderpearl.backend.vulkan.VulkanGpuTexture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import static org.lwjgl.vulkan.VK10.VK_IMAGE_USAGE_STORAGE_BIT;

@Mixin(VulkanGpuTexture.class)
public abstract class StorageImageMixin {
    // RenderPearl 26.4 exposes sampled and attachment flags but no storage flag.
    @ModifyExpressionValue(method = "<init>", at = @At(value = "INVOKE",
        target = "Lcom/mojang/renderpearl/backend/vulkan/VulkanConst;textureUsageToVk(ILcom/mojang/renderpearl/api/GpuFormat;)I"))
    private int upshift$storage(int usage, @Local(argsOnly = true) String label) {
        return label != null && label.startsWith("upshift/storage/")
            ? usage | VK_IMAGE_USAGE_STORAGE_BIT : usage;
    }
}

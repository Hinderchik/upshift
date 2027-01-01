package dev.upshift.legacy.mixin;

import dev.upshift.legacy.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.renderer.entity.EntityRenderDispatcher.class)
abstract class EntityCullMixin {
    @Inject(method="shouldRender",at=@At("HEAD"),cancellable=true)
    private void upshift$entity(net.minecraft.world.entity.Entity e,net.minecraft.client.renderer.culling.Frustum f,
            double x,double y,double z,CallbackInfoReturnable<Boolean> ci){
        Settings cfg=Settings.get();
        int d=cfg.entityDistance;
        if(cfg.world && d>0 && !(e instanceof net.minecraft.world.entity.player.Player)
                && !e.isCurrentlyGlowing() && (e.distanceToSqr(x,y,z)>(double)d*d || (cfg.cullInvisible && e.isInvisible() && e instanceof net.minecraft.world.entity.Mob)))ci.setReturnValue(false);
    }
}

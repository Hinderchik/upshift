package dev.upshift.legacy.mixin;

import dev.upshift.legacy.*;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.client.particle.ParticleEngine.class)
abstract class ParticleCullMixin {
    @Unique private int upshift$count;
    @Unique private final it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<Object> upshift$types =
        new it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap<>();

    @Inject(method="tick",at=@At("HEAD"))
    private void upshift$reset(CallbackInfo ci){
        upshift$count=0;
        upshift$types.clear();
    }

    @Inject(method="createParticle",at=@At("HEAD"),cancellable=true)
    private void upshift$particle(net.minecraft.core.particles.ParticleOptions type,double x,double y,double z,
            double dx,double dy,double dz,CallbackInfoReturnable<net.minecraft.client.particle.Particle> ci){
        Settings cfg=Settings.get();
        int d=cfg.particleDistance;
        if(!cfg.world || type.getType().getOverrideLimiter())return;
        if((d>0 && Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x,y,z)>(double)d*d)
                || (cfg.particleBudget>0 && upshift$count>=cfg.particleBudget)
                || (cfg.typeBudget>0 && upshift$types.addTo(type.getType(),1)>=cfg.typeBudget)){
            ci.setReturnValue(null);
            return;
        }
        upshift$count++;
    }
}

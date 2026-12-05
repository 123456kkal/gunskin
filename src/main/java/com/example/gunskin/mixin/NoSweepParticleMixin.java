package com.example.gunskin.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 不显示横扫攻击的刀光粒子 */
@Mixin(ParticleEngine.class)
public class NoSweepParticleMixin {
    @Inject(method = "createParticle", at = @At("HEAD"), cancellable = true, require = 0)
    private void gunskin$noSweep(CallbackInfoReturnable<Particle> cir,
                                 @Local(argsOnly = true) ParticleOptions options) {
        if (options.getType() == ParticleTypes.SWEEP_ATTACK) cir.setReturnValue(null);
    }
}

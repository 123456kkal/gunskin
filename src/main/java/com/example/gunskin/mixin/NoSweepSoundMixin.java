package com.example.gunskin.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 不播放横扫攻击的声音 */
@Mixin(ClientLevel.class)
public class NoSweepSoundMixin {
    @Inject(method = "playSeededSound", at = @At("HEAD"), cancellable = true, require = 0)
    private void gunskin$noSweep(CallbackInfo ci, @Local(argsOnly = true) Holder<SoundEvent> sound) {
        if (sound.value() == SoundEvents.PLAYER_ATTACK_SWEEP) ci.cancel();
    }
}

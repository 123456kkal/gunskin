package com.example.gunskin.mixin;

import com.example.gunskin.Animator;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 每次按下攻击都触发挥刀动画,打空气也算 */
@Mixin(Minecraft.class)
public class AttackMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), require = 0)
    private void gunskin$swing(CallbackInfoReturnable<Boolean> cir) {
        Animator.click();
    }
}

package com.example.gunskin.mixin;

import com.example.gunskin.GunRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 正在画自定义模型时隐藏原版第一人称手臂和物品 */
@Mixin(targets = "net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer")
public class FirstPersonHandMixin {
    @Inject(method = "submitArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void gunskin$hide(CallbackInfo ci) {
        if (GunRenderer.active()) ci.cancel();
    }
}

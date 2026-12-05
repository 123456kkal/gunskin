package com.example.gunskin;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionResult;

public class GunSkinClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        Config.load();
        Importer.run();
        Sounds.buildPack();
        KeyMapping.Category category = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath("gunskin", "main"));
        KeyMapping inspect = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.gunskin.inspect", InputConstants.Type.KEYBOARD, InputConstants.KEY_H, category));
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            Animator.tick();
            while (inspect.consumeClick()) Animator.play(Animator.Action.INSPECT);
        });
        ClientPreAttackCallback.EVENT.register((client, player, clickCount) -> {
            if (clickCount > 0) Animator.click();
            return false; // 不影响原版攻击
        });
        // 右键重击(只做动画,原版功能照常)
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (level.isClientSide()) Animator.play(Animator.Action.HEAVY);
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (level.isClientSide()) Animator.play(Animator.Action.HEAVY);
            return InteractionResult.PASS;
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
            if (level.isClientSide()) Animator.hit();
            return InteractionResult.PASS;
        });
        LevelRenderEvents.END_MAIN.register(context -> GunRenderer.render());
    }
}

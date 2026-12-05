package com.example.gunskin;

import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;

public class SettingsScreen extends Screen {
    private final Screen parent;
    private String item;
    private int model;
    private List<String> models = List.of();
    private EditBox box;

    public SettingsScreen(Screen parent) {
        super(Component.literal("刀具换模 - 设置"));
        this.parent = parent;
        var player = Minecraft.getInstance().player;
        this.item = player == null || player.getMainHandItem().isEmpty() ? "minecraft:iron_sword"
                : BuiltInRegistries.ITEM.getKey(player.getMainHandItem().getItem()).toString();
    }

    @Override
    protected void init() {
        models = Config.modelNames();
        int left = this.width / 2 - 100;
        box = new EditBox(this.font, left, 36, 200, 20, Component.literal("物品 id"));
        box.setMaxLength(128);
        box.setValue(item);
        addRenderableWidget(box);
        String name = models.isEmpty() ? "(没有模型)" : models.get(Math.floorMod(model, models.size()));
        button("模型: " + name, left, 60, 200, () -> model++);
        button("绑定", left, 84, 98, () -> {
            if (!models.isEmpty() && !item.isEmpty()) {
                Config.items.put(item.contains(":") ? item : "minecraft:" + item, name);
            }
        });
        button("解除绑定", left + 102, 84, 98, () -> Config.items.remove(item.contains(":") ? item : "minecraft:" + item));
        button("视野 -", left, 108, 50, () -> Config.fov = Math.max(30F, Config.fov - 5F));
        button("视野: " + (int) Config.fov, left + 52, 108, 96, () -> Config.fov = 70F);
        button("视野 +", left + 150, 108, 50, () -> Config.fov = Math.min(110F, Config.fov + 5F));
        button("提取后删除原包: " + (Config.deleteAfterImport ? "开" : "关"), left, 156, 200, () -> {
            Config.deleteAfterImport = !Config.deleteAfterImport;
            Config.save();
        });
        button("导入/重新加载", left, 132, 98, () -> {
            Importer.run();
            Sounds.buildPack();
        });
        button("完成", left + 102, 132, 98, this::onClose);
    }

    private void button(String label, int x, int y, int width, Runnable action) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> {
            item = box.getValue().trim();
            action.run();
            Animator.reloadModels();
            if (this.minecraft.gui.screen() == this) rebuildWidgets();
        }).bounds(x, y, width, 20).build());
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        g.centeredText(this.font, this.title, this.width / 2, 14, 0xFFFFFFFF);
        g.centeredText(this.font, Importer.report, this.width / 2, 180, 0xFFFFFF55);
        int y = 194;
        for (Map.Entry<String, String> e : Config.items.entrySet()) {
            if (y > this.height - 12) break;
            g.centeredText(this.font, e.getKey() + "  ->  " + e.getValue(), this.width / 2, y, 0xFFBBBBBB);
            y += 11;
        }
    }

    @Override
    public void onClose() {
        Config.save();
        this.minecraft.gui.setScreen(parent);
    }
}

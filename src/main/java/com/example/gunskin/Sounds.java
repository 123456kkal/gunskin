package com.example.gunskin;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

/**
 * 刀包音效。游戏只能播放资源包里的声音,所以把各模型文件夹(含子文件夹)里的 .ogg
 * 自动整理成资源包 resourcepacks/gunskin_sounds,玩家在游戏里启用一次即可。
 */
final class Sounds {
    private Sounds() {}

    private static String clean(String s) {
        String out = s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        // 中文等名字会全变成下划线,加上哈希避免重名
        return out.equals(s) ? out : out + "_" + Integer.toHexString(s.hashCode());
    }

    private static List<Path> oggs(String model) {
        try (Stream<Path> files = Files.walk(Config.models().resolve(model))) {
            return files.filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".ogg"))
                    .sorted().toList();
        } catch (IOException e) {
            return List.of();
        }
    }

    private static String baseName(Path file) {
        String name = file.getFileName().toString();
        return name.substring(0, name.length() - 4);
    }

    static void buildPack() {
        Path pack = FabricLoader.getInstance().getGameDir().resolve("resourcepacks").resolve("gunskin_sounds");
        Path assets = pack.resolve("assets").resolve("gunskin");
        JsonObject index = new JsonObject();
        try {
            for (String model : Config.modelNames()) {
                for (Path file : oggs(model)) {
                    String key = clean(model) + "/" + clean(baseName(file));
                    Path target = assets.resolve("sounds").resolve(key + ".ogg");
                    Files.createDirectories(target.getParent());
                    Files.copy(file, target, StandardCopyOption.REPLACE_EXISTING);
                    JsonArray list = new JsonArray();
                    list.add("gunskin:" + key);
                    JsonObject entry = new JsonObject();
                    entry.add("sounds", list);
                    index.add(key, entry);
                }
            }
            if (index.isEmpty()) return;
            Files.writeString(assets.resolve("sounds.json"), index.toString());
            Files.writeString(pack.resolve("pack.mcmeta"),
                    "{\"pack\":{\"description\":\"gunskin sounds\",\"min_format\":65,\"max_format\":999}}");
        } catch (IOException e) {
            System.err.println("[gunskin] 生成声音资源包失败: " + e);
        }
    }

    private static void play(String model, Path file) {
        SoundEvent event = SoundEvent.createVariableRangeEvent(
                Identifier.fromNamespaceAndPath("gunskin", clean(model) + "/" + clean(baseName(file))));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(event, 1F, 1F));
    }

    /** 随机播放一个文件名符合关键词的声音。返回有没有找到 */
    static boolean random(String model, String include, String exclude) {
        if (model == null) return false;
        Pattern in = Pattern.compile(include), out = Pattern.compile(exclude);
        List<Path> match = new ArrayList<>();
        for (Path file : oggs(model)) {
            String name = baseName(file).toLowerCase(Locale.ROOT);
            if (in.matcher(name).find() && !out.matcher(name).find()) match.add(file);
        }
        if (match.isEmpty()) return false;
        play(model, match.get((int) (Math.random() * match.size())));
        return true;
    }

    /** 动画里写的音效,形如 tacz:knife/draw,按最后一段文件名找 */
    static void named(String model, String effect) {
        if (model == null) return;
        String wanted = effect.substring(Math.max(effect.lastIndexOf('/'), effect.lastIndexOf(':')) + 1);
        for (Path file : oggs(model)) {
            if (baseName(file).equalsIgnoreCase(wanted)) {
                play(model, file);
                return;
            }
        }
    }
}

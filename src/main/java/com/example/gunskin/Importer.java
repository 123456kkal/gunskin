package com.example.gunskin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.fabricmc.loader.api.metadata.ModOrigin;

/**
 * 从 TACZ 格式的刀包 (zip / jar) 里提取模型、贴图、动画和音效到 config/gunskin/models。
 * mods 里未加载的刀包会移到导入文件夹;全部提取成功后删除原包。已有的模型文件夹不覆盖。
 */
final class Importer {
    /** 上次导入的结果,显示在设置界面 */
    static String report = "";
    private static int added, failed;

    private Importer() {}

    static void run() {
        added = failed = 0;
        Path game = FabricLoader.getInstance().getGameDir();
        Path inbox = FabricLoader.getInstance().getConfigDir().resolve("gunskin").resolve("import");
        try {
            Files.createDirectories(inbox);
        } catch (IOException e) {
            System.err.println("[gunskin] 无法创建导入文件夹: " + e);
        }
        // mods 里没有被游戏加载的刀包,先移到导入文件夹
        for (Path file : archives(game.resolve("mods"))) {
            if (loaded(file) || !pack(file, false).recognized) continue;
            try {
                Path target = inbox.resolve(file.getFileName());
                if (!Files.exists(target)) Files.move(file, target);
            } catch (IOException e) {
                System.err.println("[gunskin] 移动 " + file.getFileName() + " 失败: " + e);
            }
        }
        for (Path file : archives(inbox)) {
            // 只有全部提取成功才删除原文件
            if (pack(file, true).complete && Config.deleteAfterImport) {
                try {
                    Files.delete(file);
                    System.out.println("[gunskin] 已提取并删除 " + file.getFileName());
                } catch (IOException e) {
                    System.err.println("[gunskin] 删除 " + file.getFileName() + " 失败: " + e);
                }
            }
        }
        // tacz 文件夹可能还在给别的模组用,只读不动
        for (Path file : archives(game.resolve("tacz"))) pack(file, true);
        report = "本次导入 " + added + " 个模型" + (failed > 0 ? ", " + failed + " 个缺文件(见日志)" : "");
        System.out.println("[gunskin] " + report);
    }

    private static final class Result {
        boolean recognized;
        boolean complete;
    }

    private static List<Path> archives(Path dir) {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> files = Files.list(dir)) {
            return files.filter(Files::isRegularFile).sorted().filter(p -> {
                String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                // .disabled 是被启动器禁用的模组,也可以提取
                return n.endsWith(".zip") || n.endsWith(".jar") || n.endsWith(".disabled");
            }).toList();
        } catch (IOException e) {
            System.err.println("[gunskin] 扫描 " + dir + " 失败: " + e);
            return List.of();
        }
    }

    /** 正在运行的模组绝对不能动 */
    private static boolean loaded(Path file) {
        for (ModContainer mod : FabricLoader.getInstance().getAllMods()) {
            if (mod.getOrigin().getKind() != ModOrigin.Kind.PATH) continue;
            for (Path path : mod.getOrigin().getPaths()) {
                try {
                    if (Files.isSameFile(path, file)) return true;
                } catch (IOException ignored) {
                    // 比较不了的路径跳过
                }
            }
        }
        return false;
    }

    private static Result pack(Path file, boolean extract) {
        try {
            try {
                return read(file, StandardCharsets.UTF_8, extract);
            } catch (IllegalArgumentException | java.util.zip.ZipException e) {
                return read(file, Charset.forName("GBK"), extract); // 国内打包的压缩包常用 GBK 文件名
            }
        } catch (Exception e) {
            System.err.println("[gunskin] 读取 " + file.getFileName() + " 失败: " + e);
            return new Result();
        }
    }

    private static Result read(Path file, Charset charset, boolean extract) throws IOException {
        Result result = new Result();
        try (ZipFile zip = new ZipFile(file.toFile(), charset)) {
            Map<String, ZipEntry> entries = new LinkedHashMap<>();
            for (ZipEntry e : Collections.list(zip.entries())) {
                int at = e.getName().indexOf("assets/");
                if (!e.isDirectory() && at >= 0 && e.getSize() < 32_000_000) {
                    entries.put(e.getName().substring(at).toLowerCase(Locale.ROOT), e);
                }
            }
            if (entries.keySet().stream().noneMatch(n -> n.contains("/geo_models/"))) return result;
            int knives = 0;
            boolean all = true;
            // display 文件写明了每把刀用哪个模型、贴图、动画
            for (Map.Entry<String, ZipEntry> e : entries.entrySet()) {
                String path = e.getKey();
                if (!path.endsWith(".json")
                        || !(path.contains("display/guns/") || path.contains("guns/display/"))) continue;
                try {
                    JsonObject json = json(zip, e.getValue());
                    if (!json.has("model") || !json.has("texture")) continue;
                    knives++;
                    result.recognized = true;
                    if (extract) all &= knife(zip, entries, path, json);
                } catch (RuntimeException ex) {
                    System.err.println("[gunskin] 跳过 " + path + ": " + ex);
                    failed++;
                    all = false;
                }
            }
            result.complete = extract && knives > 0 && all;
        }
        return result;
    }

    private static JsonObject json(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            return JsonParser.parseString(new String(in.readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /** "ns:path" -> "assets/ns/<folder>/path<ext>" */
    private static String locate(String id, String folder, String extension) {
        int colon = id.indexOf(':');
        String ns = colon < 0 ? "tacz" : id.substring(0, colon);
        return ("assets/" + ns + "/" + folder + "/" + id.substring(colon + 1) + extension).toLowerCase(Locale.ROOT);
    }

    private static boolean knife(ZipFile zip, Map<String, ZipEntry> entries, String displayPath, JsonObject display)
            throws IOException {
        String name = displayPath.substring(displayPath.lastIndexOf('/') + 1)
                .replace(".json", "").replace("_display", "").replaceAll("[^a-z0-9_.-]", "_");
        Path dir = Config.models().resolve(name);

        ZipEntry model = entries.get(locate(display.get("model").getAsString(), "geo_models", ".json"));
        ZipEntry texture = entries.get(locate(display.get("texture").getAsString(), "textures", ".png"));
        if (model == null || texture == null) {
            System.err.println("[gunskin] " + name + ": 找不到模型或贴图");
            failed++;
            return false;
        }
        ZipEntry animation = display.has("animation")
                ? entries.get(locate(display.get("animation").getAsString(), "animations", ".animation.json")) : null;
        if (Files.exists(dir)) {
            // 已经有同名文件夹: 内容大小一致才算提取过,否则保留原包
            return same(dir.resolve("model.geo.json"), model) && same(dir.resolve("texture.png"), texture)
                    && animation != null && same(dir.resolve("model.animation.json"), animation);
        }
        Files.createDirectories(dir);
        copy(zip, model, dir.resolve("model.geo.json"));
        copy(zip, texture, dir.resolve("texture.png"));

        if (animation != null) {
            copy(zip, animation, dir.resolve("model.animation.json"));
            JsonObject all = json(zip, animation).getAsJsonObject("animations");
            if (all != null) {
                for (var anim : all.entrySet()) {
                    JsonElement cues = anim.getValue().getAsJsonObject().get("sound_effects");
                    if (cues == null) continue;
                    for (var cue : cues.getAsJsonObject().entrySet()) {
                        JsonElement v = cue.getValue().isJsonArray()
                                ? cue.getValue().getAsJsonArray().get(0) : cue.getValue();
                        if (v.isJsonObject() && v.getAsJsonObject().has("effect")) {
                            sound(zip, entries, dir, v.getAsJsonObject().get("effect").getAsString(), null);
                        }
                    }
                }
            }
        } else {
            System.err.println("[gunskin] " + name + ": 没有 .animation.json 动画(可能是 gltf),只导入了模型");
        }
        if (display.has("sounds")) {
            for (var s : display.getAsJsonObject("sounds").entrySet()) {
                sound(zip, entries, dir, s.getValue().getAsString(), s.getKey());
            }
        }
        added++;
        // 动画没提取到时返回 false,原包留着
        return animation != null;
    }

    private static boolean same(Path file, ZipEntry entry) throws IOException {
        return Files.exists(file) && Files.size(file) == entry.getSize();
    }

    private static void sound(ZipFile zip, Map<String, ZipEntry> entries, Path dir, String id, String use)
            throws IOException {
        ZipEntry entry = entries.get(locate(id, "tacz_sounds", ".ogg"));
        if (entry == null) return;
        String file = id.substring(Math.max(id.lastIndexOf('/'), id.lastIndexOf(':')) + 1)
                .replaceAll("[^A-Za-z0-9_.-]", "_");
        Path sounds = dir.resolve("sounds");
        Files.createDirectories(sounds);
        copy(zip, entry, sounds.resolve(file + ".ogg"));
        // 文件名看不出用途时,再按用途名存一份,方便按关键词播放
        if (use != null && !file.toLowerCase(Locale.ROOT).contains(use.toLowerCase(Locale.ROOT))) {
            copy(zip, entry, sounds.resolve(use.replaceAll("[^A-Za-z0-9_.-]", "_") + ".ogg"));
        }
    }

    private static void copy(ZipFile zip, ZipEntry entry, Path target) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            Files.copy(in, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

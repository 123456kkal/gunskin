package com.example.gunskin;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;

/** config/gunskin/config.json 保存绑定;config/gunskin/models/<名字>/ 放模型 */
public final class Config {
    /** 物品 id -> 模型文件夹名 */
    public static final Map<String, String> items = new LinkedHashMap<>();
    public static float fov = 70F;
    public static boolean deleteAfterImport = true;

    private Config() {}

    private static Path root() {
        return FabricLoader.getInstance().getConfigDir().resolve("gunskin");
    }

    public static Path models() {
        return root().resolve("models");
    }

    public static List<String> modelNames() {
        List<String> names = new ArrayList<>();
        try (Stream<Path> list = Files.list(models())) {
            list.filter(Files::isDirectory).forEach(p -> names.add(p.getFileName().toString()));
        } catch (IOException e) {
            System.err.println("[gunskin] 读取模型目录失败: " + e);
        }
        names.sort(String::compareTo);
        return names;
    }

    public static void load() {
        try {
            Files.createDirectories(models());
            example();
            Path file = root().resolve("config.json");
            if (!Files.exists(file)) return;
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            items.clear();
            if (json.has("items")) {
                json.getAsJsonObject("items").entrySet()
                        .forEach(e -> items.put(e.getKey(), e.getValue().getAsString()));
            }
            if (json.has("fov")) fov = json.get("fov").getAsFloat();
            if (json.has("deleteAfterImport")) deleteAfterImport = json.get("deleteAfterImport").getAsBoolean();
        } catch (Exception e) {
            System.err.println("[gunskin] 读取配置失败: " + e);
        }
    }

    public static void save() {
        JsonObject json = new JsonObject();
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        json.add("items", gson.toJsonTree(items));
        json.addProperty("fov", fov);
        json.addProperty("deleteAfterImport", deleteAfterImport);
        try {
            Files.writeString(root().resolve("config.json"), gson.toJson(json), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[gunskin] 保存配置失败: " + e);
        }
    }

    /** 第一次启动时放一个自带的示例模型,用来确认模组能正常显示 */
    private static void example() throws IOException {
        Path dir = models().resolve("example_blade");
        if (Files.exists(dir)) return;
        Files.createDirectories(dir);
        for (String name : new String[] {"model.geo.json", "model.animation.json", "texture.png"}) {
            try (InputStream in = Config.class.getResourceAsStream("/example_blade/" + name)) {
                if (in != null) Files.copy(in, dir.resolve(name));
            }
        }
    }
}

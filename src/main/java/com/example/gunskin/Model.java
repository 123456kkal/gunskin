package com.example.gunskin;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 读取基岩版几何模型(TACZ 用的格式)。坐标换成 Blockbench 里看到的方向,单位是像素 */
final class Model {
    /** 一个面: 4 个角(左上 左下 右下 右上)和对应的贴图坐标 */
    record Quad(Vector3f[] corners, float[] uv) {}

    static final class Bone {
        String name;
        String parent;
        final Vector3f pivot = new Vector3f();
        final Vector3f rotation = new Vector3f(); // 弧度
        final List<Quad> quads = new ArrayList<>();
    }

    final Map<String, Bone> bones = new LinkedHashMap<>();
    final Map<String, Anim> anims = new HashMap<>();
    DynamicTexture texture;
    float textureWidth = 64, textureHeight = 64;
    final Vector3f offset = new Vector3f();
    float scale = 1F;
    final List<String> hidden = new ArrayList<>(List.of("mag_extended_1", "mag_extended_2",
            "mag_extended_3", "muzzle_flash", "handguard_tactical", "mount"));

    static Model load(Path dir) throws IOException {
        Model model = new Model();
        List<Path> files;
        try (Stream<Path> list = Files.list(dir)) {
            // 名字带 default 的先读,后面的专用动画覆盖它
            files = list.sorted((a, b) -> {
                boolean x = a.getFileName().toString().contains("default");
                boolean y = b.getFileName().toString().contains("default");
                return x == y ? a.compareTo(b) : x ? -1 : 1;
            }).toList();
        }
        boolean geometry = false;
        for (Path file : files) {
            String name = file.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
            if (name.endsWith(".png") && model.texture == null) {
                try (InputStream in = Files.newInputStream(file)) {
                    NativeImage image = NativeImage.read(in);
                    model.texture = new DynamicTexture(() -> "gunskin " + name, image);
                }
            } else if (name.endsWith(".json")) {
                JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                if (json.has("minecraft:geometry")) {
                    model.geometry(json.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject());
                    geometry = true;
                } else if (json.has("animations")) {
                    Anim.read(json.getAsJsonObject("animations"), model.anims);
                } else if (name.equals("gunskin.json")) {
                    model.options(json);
                }
            }
        }
        if (!geometry || model.texture == null) {
            throw new IOException("文件夹里需要一个几何模型 json 和一张 png 贴图: " + dir);
        }
        return model;
    }

    private void options(JsonObject json) {
        if (json.has("offset")) offset.set(vector(json.get("offset")));
        if (json.has("scale")) scale = json.get("scale").getAsFloat();
        if (json.has("hide")) json.getAsJsonArray("hide").forEach(e -> hidden.add(e.getAsString()));
    }

    private static Vector3f vector(JsonElement e) {
        JsonArray a = e.getAsJsonArray();
        return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
    }

    private static Vector3f vector(JsonObject o, String key) {
        return o.has(key) ? vector(o.get(key)) : new Vector3f();
    }

    /** 文件里的 x 轴和旋转的 x/y 与 Blockbench 相反 */
    private static Vector3f point(Vector3f v) {
        return new Vector3f(-v.x, v.y, v.z);
    }

    private static Vector3f angles(Vector3f v) {
        return new Vector3f((float) Math.toRadians(-v.x), (float) Math.toRadians(-v.y),
                (float) Math.toRadians(v.z));
    }

    private void geometry(JsonObject geo) {
        JsonObject description = geo.getAsJsonObject("description");
        textureWidth = description.get("texture_width").getAsFloat();
        textureHeight = description.get("texture_height").getAsFloat();
        for (JsonElement element : geo.getAsJsonArray("bones")) {
            JsonObject json = element.getAsJsonObject();
            Bone bone = new Bone();
            bone.name = json.get("name").getAsString();
            bone.parent = json.has("parent") ? json.get("parent").getAsString() : null;
            bone.pivot.set(point(vector(json, "pivot")));
            bone.rotation.set(angles(vector(json, "rotation")));
            if (json.has("cubes")) {
                boolean mirror = json.has("mirror") && json.get("mirror").getAsBoolean();
                for (JsonElement cube : json.getAsJsonArray("cubes")) {
                    cube(cube.getAsJsonObject(), mirror, bone.quads);
                }
            }
            bones.put(bone.name, bone);
        }
    }

    private static void cube(JsonObject json, boolean mirror, List<Quad> out) {
        Vector3f origin = vector(json, "origin");
        Vector3f size = vector(json, "size");
        float inflate = json.has("inflate") ? json.get("inflate").getAsFloat() : 0F;
        if (json.has("mirror")) mirror = json.get("mirror").getAsBoolean();
        Vector3f from = new Vector3f(-(origin.x + size.x), origin.y, origin.z).sub(inflate, inflate, inflate);
        Vector3f to = new Vector3f(-origin.x, origin.y + size.y, origin.z + size.z).add(inflate, inflate, inflate);

        Matrix4f turn = new Matrix4f();
        if (json.has("rotation")) {
            Vector3f pivot = point(vector(json, "pivot"));
            Vector3f r = angles(vector(json, "rotation"));
            turn.translate(pivot).rotateZ(r.z).rotateY(r.y).rotateX(r.x).translate(-pivot.x, -pivot.y, -pivot.z);
        }

        Map<String, float[]> faces = new HashMap<>(); // {u0, v0, u1, v1}
        JsonElement uv = json.get("uv");
        if (uv == null) return;
        if (uv.isJsonArray()) {
            boxUv(faces, uv.getAsJsonArray().get(0).getAsFloat(), uv.getAsJsonArray().get(1).getAsFloat(),
                    (float) Math.floor(size.x), (float) Math.floor(size.y), (float) Math.floor(size.z), mirror);
        } else {
            for (Map.Entry<String, JsonElement> e : uv.getAsJsonObject().entrySet()) {
                JsonObject face = e.getValue().getAsJsonObject();
                JsonArray at = face.getAsJsonArray("uv");
                JsonArray span = face.getAsJsonArray("uv_size");
                float u = at.get(0).getAsFloat(), v = at.get(1).getAsFloat();
                float w = span == null ? 0 : span.get(0).getAsFloat();
                float h = span == null ? 0 : span.get(1).getAsFloat();
                boolean flip = e.getKey().equals("up") || e.getKey().equals("down");
                faces.put(e.getKey(), flip ? new float[] {u + w, v + h, u, v} : new float[] {u, v, u + w, v + h});
            }
        }
        box(from, to, faces, turn, out);
    }

    static void boxUv(Map<String, float[]> faces, float u, float v, float w, float h, float d, boolean mirror) {
        faces.put("east", new float[] {u, v + d, u + d, v + d + h});
        faces.put("north", new float[] {u + d, v + d, u + d + w, v + d + h});
        faces.put("west", new float[] {u + d + w, v + d, u + 2 * d + w, v + d + h});
        faces.put("south", new float[] {u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h});
        faces.put("up", new float[] {u + d + w, v + d, u + d, v});
        faces.put("down", new float[] {u + d + 2 * w, v, u + d + w, v + d});
        if (mirror) {
            faces.values().forEach(f -> {
                float swap = f[0];
                f[0] = f[2];
                f[2] = swap;
            });
            float[] east = faces.get("east");
            faces.put("east", faces.get("west"));
            faces.put("west", east);
        }
    }

    static void box(Vector3f a, Vector3f b, Map<String, float[]> faces, Matrix4f turn, List<Quad> out) {
        float x0 = a.x, y0 = a.y, z0 = a.z, x1 = b.x, y1 = b.y, z1 = b.z;
        Object[][] sides = {
                {"north", new float[] {x1, y1, z0, x1, y0, z0, x0, y0, z0, x0, y1, z0}},
                {"south", new float[] {x0, y1, z1, x0, y0, z1, x1, y0, z1, x1, y1, z1}},
                {"east", new float[] {x1, y1, z1, x1, y0, z1, x1, y0, z0, x1, y1, z0}},
                {"west", new float[] {x0, y1, z0, x0, y0, z0, x0, y0, z1, x0, y1, z1}},
                {"up", new float[] {x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0}},
                {"down", new float[] {x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1}}};
        for (Object[] side : sides) {
            float[] uv = faces.get((String) side[0]);
            if (uv == null) continue;
            float[] p = (float[]) side[1];
            Vector3f[] corners = new Vector3f[4];
            for (int i = 0; i < 4; i++) {
                corners[i] = turn.transformPosition(new Vector3f(p[i * 3], p[i * 3 + 1], p[i * 3 + 2]));
            }
            out.add(new Quad(corners, new float[] {uv[0], uv[1], uv[0], uv[3], uv[2], uv[3], uv[2], uv[1]}));
        }
    }

    void close() {
        if (texture != null) texture.close();
    }
}

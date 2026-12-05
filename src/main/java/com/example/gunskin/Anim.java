package com.example.gunskin;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 基岩版 .animation.json。每根骨骼三个通道: 旋转 / 位移 / 缩放 */
final class Anim {
    private record Key(float time, float[] pre, float[] post, boolean smooth) {}

    static final String[] CHANNELS = {"rotation", "position", "scale"};

    record Cue(float time, String effect) {}

    final List<Cue> cues = new ArrayList<>();
    float length;
    boolean loop;
    private final Map<String, List<List<Key>>> bones = new HashMap<>();

    static void read(JsonObject all, Map<String, Anim> out) {
        for (Map.Entry<String, JsonElement> entry : all.entrySet()) {
            JsonObject json = entry.getValue().getAsJsonObject();
            Anim anim = new Anim();
            anim.loop = json.has("loop") && json.get("loop").getAsJsonPrimitive().isBoolean()
                    && json.get("loop").getAsBoolean();
            float last = 0F;
            if (json.has("bones")) {
                for (Map.Entry<String, JsonElement> bone : json.getAsJsonObject("bones").entrySet()) {
                    List<List<Key>> channels = new ArrayList<>();
                    for (String channel : CHANNELS) {
                        List<Key> keys = keys(bone.getValue().getAsJsonObject().get(channel));
                        if (!keys.isEmpty()) last = Math.max(last, keys.getLast().time);
                        channels.add(keys);
                    }
                    anim.bones.put(bone.getKey(), channels);
                }
            }
            if (json.has("sound_effects")) {
                for (Map.Entry<String, JsonElement> cue : json.getAsJsonObject("sound_effects").entrySet()) {
                    JsonElement value = cue.getValue().isJsonArray()
                            ? cue.getValue().getAsJsonArray().get(0) : cue.getValue();
                    if (value.isJsonObject() && value.getAsJsonObject().has("effect")) {
                        anim.cues.add(new Cue(Float.parseFloat(cue.getKey()),
                                value.getAsJsonObject().get("effect").getAsString()));
                    }
                }
            }
            anim.length = json.has("animation_length") ? json.get("animation_length").getAsFloat() : last;
            out.put(entry.getKey(), anim);
        }
    }

    private static List<Key> keys(JsonElement e) {
        List<Key> keys = new ArrayList<>();
        if (e == null) return keys;
        boolean timeline = e.isJsonObject() && !e.getAsJsonObject().has("post") && !e.getAsJsonObject().has("vector");
        if (!timeline) {
            keys.add(key(0F, e));
        } else {
            for (Map.Entry<String, JsonElement> k : e.getAsJsonObject().entrySet()) {
                keys.add(key(Float.parseFloat(k.getKey()), k.getValue()));
            }
            keys.sort(Comparator.comparingDouble(Key::time));
        }
        return keys;
    }

    private static Key key(float time, JsonElement e) {
        if (e.isJsonObject()) {
            JsonObject o = e.getAsJsonObject();
            if (o.has("vector")) return new Key(time, value(o.get("vector")), value(o.get("vector")), false);
            float[] post = value(o.get(o.has("post") ? "post" : "pre"));
            float[] pre = o.has("pre") ? value(o.get("pre")) : post;
            boolean smooth = o.has("lerp_mode") && o.get("lerp_mode").getAsString().equals("catmullrom");
            return new Key(time, pre, post, smooth);
        }
        float[] v = value(e);
        return new Key(time, v, v, false);
    }

    private static float[] value(JsonElement e) {
        if (e.isJsonObject()) return value(e.getAsJsonObject().get("vector"));
        if (e.isJsonArray()) {
            return new float[] {number(e.getAsJsonArray().get(0)), number(e.getAsJsonArray().get(1)),
                    number(e.getAsJsonArray().get(2))};
        }
        float n = number(e);
        return new float[] {n, n, n};
    }

    /** molang 表达式不支持,当 0 处理 */
    private static float number(JsonElement e) {
        try {
            return e.getAsFloat();
        } catch (NumberFormatException ex) {
            return 0F;
        }
    }

    /** 把时间 t 的值写进 pose。pose: 骨骼名 -> {rx ry rz, px py pz, sx sy sz} */
    void sample(float t, Map<String, float[]> pose, boolean additive) {
        for (Map.Entry<String, List<List<Key>>> bone : bones.entrySet()) {
            float[] out = pose.computeIfAbsent(bone.getKey(), k -> rest());
            for (int c = 0; c < 3; c++) {
                List<Key> keys = bone.getValue().get(c);
                if (keys.isEmpty() || (additive && c == 2)) continue;
                for (int axis = 0; axis < 3; axis++) {
                    float v = at(keys, t, axis);
                    out[c * 3 + axis] = additive ? out[c * 3 + axis] + v : v;
                }
            }
        }
    }

    static float[] rest() {
        return new float[] {0, 0, 0, 0, 0, 0, 1, 1, 1};
    }

    private static float at(List<Key> keys, float t, int axis) {
        if (t <= keys.getFirst().time) return keys.getFirst().pre[axis];
        if (t >= keys.getLast().time) return keys.getLast().post[axis];
        int i = 0;
        while (t >= keys.get(i + 1).time) i++;
        Key a = keys.get(i), b = keys.get(i + 1);
        float u = (t - a.time) / (b.time - a.time);
        float p1 = a.post[axis], p2 = b.pre[axis];
        if (!a.smooth && !b.smooth) return p1 + (p2 - p1) * u;
        float p0 = i > 0 ? keys.get(i - 1).post[axis] : p1;
        float p3 = i + 2 < keys.size() ? keys.get(i + 2).pre[axis] : p2;
        float u2 = u * u, u3 = u2 * u;
        return 0.5F * (2 * p1 + (p2 - p0) * u + (2 * p0 - 5 * p1 + 4 * p2 - p3) * u2
                + (3 * p1 - p0 - 3 * p2 + p3) * u3);
    }
}

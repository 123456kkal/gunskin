package com.example.gunskin;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;

/** 决定现在拿着哪个模型、播哪个动画 */
public final class Animator {
    enum Action { DRAW, ATTACK, HEAVY, INSPECT }

    private static int combo;
    private static float lastClick;
    private static boolean attacking, queued, keyWasDown;

    private static final float BLEND = 0.12F;
    private static final Map<String, Model> cache = new HashMap<>();
    private static String heldKey = "";
    static Model current;
    private static String modelName;
    private static float cueTime;
    private static Anim action;      // 一次性动画(掏出/挥砍/检视)
    private static float actionStart;
    private static Anim lastBase;
    private static float baseStart, blendStart;
    private static Map<String, float[]> shown = new HashMap<>(), from = new HashMap<>();

    private static float now() {
        return (System.nanoTime() % 1_000_000_000_000L) / 1e9F;
    }

    static void reloadModels() {
        cache.values().forEach(m -> {
            if (m != null) m.close();
        });
        cache.clear();
        current = null;
        heldKey = "";
    }

    /** 收到一次攻击按键。几个来源可能同时触发,短时间内只算一次 */
    public static void click() {
        float t = now();
        if (Math.abs(t - lastClick) < 0.08F) return;
        lastClick = t;
        // 当前这刀还没挥到一半多,先记下来,挥完前段再接,避免动作被打断得一顿一顿
        if (attacking && action != null && t - actionStart < Math.min(0.45F, action.length * 0.6F)) queued = true;
        else play(Action.ATTACK);
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        // 没在画模型时(第三人称等)也要让动画结束
        if (!GunRenderer.active() && action != null && now() - actionStart > action.length) action = null;
        boolean down = mc.options.keyAttack.isDown();
        if (down && !keyWasDown) click();
        keyWasDown = down;
        String name = null;
        String key = "";
        if (mc.player != null && !mc.player.getMainHandItem().isEmpty()) {
            String id = BuiltInRegistries.ITEM.getKey(mc.player.getMainHandItem().getItem()).toString();
            name = Config.items.get(id);
            key = mc.player.getInventory().getSelectedSlot() + ":" + id;
        }
        if (key.equals(heldKey)) {
            // 按住左键: 上一刀播完马上接下一刀
            if (current != null && action == null && down) play(Action.ATTACK);
            return;
        }
        heldKey = key;
        modelName = name;
        current = name == null ? null : load(name);
        action = lastBase = null;
        attacking = queued = false;
        combo = 0;
        shown = new HashMap<>();
        from = new HashMap<>();
        play(Action.DRAW);
    }

    private static Model load(String name) {
        if (!cache.containsKey(name)) {
            Model model = null;
            try {
                model = Model.load(Config.models().resolve(name));
            } catch (Exception e) {
                System.err.println("[gunskin] 模型 " + name + " 加载失败: " + e);
                e.printStackTrace();
            }
            cache.put(name, model);
        }
        return cache.get(name);
    }

    private static Anim find(String... names) {
        for (String name : names) {
            Anim anim = current.anims.get(name);
            if (anim != null) return anim;
        }
        return null;
    }

    /** 名字里带任一关键词(且不带排除词)的动画,按名字排序。各家刀包命名不一样,所以按关键词找 */
    private static List<Anim> matching(String include, String exclude) {
        Pattern in = Pattern.compile(include), out = Pattern.compile(exclude);
        return current.anims.keySet().stream().sorted()
                .filter(n -> in.matcher(n.toLowerCase(Locale.ROOT)).find()
                        && !out.matcher(n.toLowerCase(Locale.ROOT)).find())
                .map(current.anims::get).toList();
    }

    static void play(Action type) {
        if (current == null || Minecraft.getInstance().gui.screen() != null) return;
        String heavyWords = "heavy|stab|melee_push|melee_stock|secondary";
        String notAttack = "idle|inspect|draw|put_away|run|walk";
        List<Anim> light = matching("melee|attack|slash|swing|light|hit", heavyWords + "|" + notAttack);
        List<Anim> heavy = matching(heavyWords, notAttack);
        if (type == Action.ATTACK) {
            if (light.isEmpty()) light = matching("shoot|fire", notAttack);
            if (light.isEmpty()) light = heavy;
            if (light.isEmpty()) return;
            // 每第三次挥砍换成重击;切换物品时重新计数
            combo++;
            if (combo % 3 == 0 && !heavy.isEmpty()) {
                Anim swing = heavy.get((combo / 3 - 1) % heavy.size());
                start(swing);
                if (swing.cues.isEmpty() && !Sounds.random(modelName, "heavy|stab", "hit")) swingSound();
            } else {
                Anim swing = light.get((combo - combo / 3 - 1) % light.size());
                start(swing);
                if (swing.cues.isEmpty()) swingSound();
            }
            attacking = true;
        } else if (type == Action.HEAVY) {
            if (!heavy.isEmpty() && (action == null || !heavy.contains(action))) {
                start(heavy.getFirst());
                if (action.cues.isEmpty() && !Sounds.random(modelName, "heavy|stab", "hit")) swingSound();
            }
        } else if (type == Action.INSPECT) {
            List<Anim> inspect = matching("inspect", "empty");
            if (!inspect.isEmpty()) {
                start(inspect.get((int) (Math.random() * inspect.size())));
                if (action.cues.isEmpty()) Sounds.random(modelName, "inspect", "hit");
            }
        } else {
            List<Anim> draw = matching("draw|equip|deploy|pull_?out", "put_away");
            if (!draw.isEmpty()) start(draw.getFirst());
            if (draw.isEmpty() || draw.getFirst().cues.isEmpty()) {
                Sounds.random(modelName, "draw|equip|deploy|pull", "hit|put");
            }
        }
    }

    private static void swingSound() {
        Sounds.random(modelName, "swing|slash|attack|melee|swoosh|whoosh", "hit|heavy|stab|flesh");
    }

    /** 打到生物时 */
    static void hit() {
        if (current != null) Sounds.random(modelName, "hit|flesh|impact", "wall|block");
    }

    private static void start(Anim anim) {
        if (anim == null) return;
        action = anim;
        attacking = queued = false;
        actionStart = now();
        cueTime = -1F;
        blend();
    }

    private static void blend() {
        from = new HashMap<>(shown);
        blendStart = now();
    }

    /** 这一帧各骨骼的姿势 */
    static Map<String, float[]> pose() {
        float now = now();
        Minecraft mc = Minecraft.getInstance();
        Map<String, float[]> pose = new HashMap<>();
        Anim idle = find("static_idle", "idle");
        if (idle != null) idle.sample(0F, pose, false);

        // 连击: 挥到 3/4 时直接接下一刀,中间不回到待机姿势
        if (attacking && action != null && now - actionStart > action.length * 0.75F
                && (queued || mc.options.keyAttack.isDown())) {
            play(Action.ATTACK);
        }
        if (action != null && now - actionStart > action.length) {
            action = null;
            attacking = queued = false;
            blend();
        }
        if (action != null) {
            float t = now - actionStart;
            for (Anim.Cue cue : action.cues) {
                if (cue.time() > cueTime && cue.time() <= t) Sounds.named(modelName, cue.effect());
            }
            cueTime = t;
            action.sample(t, pose, false);
        } else {
            var v = mc.player.getDeltaMovement();
            boolean moving = Math.hypot(v.x, v.z) > 0.05 && mc.player.onGround();
            Anim base = moving && mc.player.isSprinting() ? find("run", "run_hold")
                    : moving ? find("walk_forward", "walk", "walk_aiming") : find("idle", "static_idle");
            if (base != lastBase) {
                lastBase = base;
                baseStart = now;
                blend();
            }
            if (base != null && base.length > 0) base.sample((now - baseStart) % base.length, pose, false);
            // 刀包没有会动的待机动画时,加一点呼吸起伏,不至于完全定住
            if (!moving && (base == null || base.length < 0.3F) && current.bones.containsKey("root")) {
                float[] root = pose.computeIfAbsent("root", k -> Anim.rest());
                root[3] += (float) Math.sin(now * 0.9F) * 0.12F;
                root[4] += (float) Math.sin(now * 1.8F) * 0.2F;
            }
        }
        // 切换动画时和上一个姿势过渡一下
        float k = (now - blendStart) / BLEND;
        if (k >= 0 && k < 1) {
            for (String bone : from.keySet()) pose.computeIfAbsent(bone, b -> Anim.rest());
            for (Map.Entry<String, float[]> e : pose.entrySet()) {
                float[] old = from.getOrDefault(e.getKey(), Anim.rest());
                float[] v = e.getValue();
                float w = k * k * (3F - 2F * k);
                for (int i = 0; i < 9; i++) {
                    float d = v[i] - old[i];
                    if (i < 3) d -= 360F * Math.round(d / 360F);
                    v[i] = v[i] - d * (1F - w);
                }
            }
        }
        shown = pose;
        return pose;
    }
}

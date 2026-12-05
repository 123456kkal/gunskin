package com.example.gunskin;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.pipeline.UniformType;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** 世界画完后,用自己的管线把第一人称的模型和手臂画上去 */
public final class GunRenderer {
    private static final int MAX_VERTICES = 120_000;
    private static final int STRIDE = 20; // 位置 3 float + 贴图 2 float

    private static boolean broken;
    private static RenderPipeline pipeline;
    private static GpuBuffer gunVertices, armVertices, info;

    private GunRenderer() {}

    public static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return !broken && Animator.current != null && mc.player != null
                && mc.getCameraEntity() == mc.player && mc.options.getCameraType().isFirstPerson()
                && !mc.player.isSpectator();
    }

    static void render() {
        if (!active()) return;
        try {
            draw();
        } catch (Throwable t) {
            broken = true;
            System.err.println("[gunskin] 渲染失败,已改回原版: " + t);
            t.printStackTrace();
        }
    }

    private static void draw() {
        Minecraft mc = Minecraft.getInstance();
        Model model = Animator.current;
        ensure();
        Map<String, float[]> pose = Animator.pose();
        Map<String, Matrix4f> matrices = new HashMap<>();
        for (String name : model.bones.keySet()) matrix(model, name, pose, matrices, 0);

        // 相机放在 idle_view 骨骼上,朝 -Z 看
        Matrix4f view = new Matrix4f();
        Model.Bone eye = model.bones.get("idle_view");
        view.translate(model.offset.x / 16F, model.offset.y / 16F, model.offset.z / 16F);
        view.scale(model.scale / 16F);
        if (eye != null) {
            Matrix4f rest = matrix(model, "idle_view", Map.of(), new HashMap<>(), 0);
            view.mul(rest.translate(eye.pivot).invert(new Matrix4f()));
        } else {
            view.translate(0F, -20F, -10F);
        }

        List<float[]> gun = new ArrayList<>();
        for (Model.Bone bone : model.bones.values()) {
            if (bone.quads.isEmpty() || hidden(model, bone, 0)) continue;
            Matrix4f full = new Matrix4f(view).mul(matrices.get(bone.name));
            for (Model.Quad quad : bone.quads) emit(gun, full, quad, model.textureWidth, model.textureHeight);
        }

        List<float[]> arms = new ArrayList<>();
        boolean slim = mc.player.getSkin().model().toString().equalsIgnoreCase("slim");
        arm(model, view, matrices, arms, "righthand_pos", true, slim);
        arm(model, view, matrices, arms, "lefthand_pos", false, slim);

        RenderTarget main = mc.gameRenderer.mainRenderTarget();
        var pos = mc.player.blockPosition().above();
        float light = 0.25F + 0.75F * mc.level.getMaxLocalRawBrightness(pos) / 15F;
        float tan = (float) Math.tan(Math.toRadians(Config.fov) / 2);
        try (var map = info.map(false, true)) {
            Std140Builder.intoBuffer(map.data())
                    .putVec4(1F / (tan * main.width / main.height), 1F / tan, light, 0F);
        }
        var skin = mc.getTextureManager().getTexture(mc.player.getSkin().body().texturePath());
        boolean cleared = pass(main, gunVertices, gun, model.texture.getTextureView(), true);
        pass(main, armVertices, arms, skin.getTextureView(), !cleared);
    }

    private static boolean hidden(Model model, Model.Bone bone, int depth) {
        if (model.hidden.contains(bone.name)) return true;
        Model.Bone parent = bone.parent == null ? null : model.bones.get(bone.parent);
        return parent != null && depth < 64 && hidden(model, parent, depth + 1);
    }

    private static Matrix4f matrix(Model model, String name, Map<String, float[]> pose,
                                   Map<String, Matrix4f> done, int depth) {
        Matrix4f cached = done.get(name);
        if (cached != null) return new Matrix4f(cached);
        Model.Bone bone = model.bones.get(name);
        Matrix4f m = bone.parent != null && model.bones.containsKey(bone.parent) && depth < 64
                ? matrix(model, bone.parent, pose, done, depth + 1) : new Matrix4f();
        float[] a = pose.getOrDefault(name, Anim.rest());
        // 动画里的旋转 x/y、位移 x 同样要取反
        m.translate(bone.pivot.x - a[3], bone.pivot.y + a[4], bone.pivot.z + a[5]);
        m.rotateZ(bone.rotation.z + (float) Math.toRadians(a[2]));
        m.rotateY(bone.rotation.y - (float) Math.toRadians(a[1]));
        m.rotateX(bone.rotation.x - (float) Math.toRadians(a[0]));
        m.scale(a[6], a[7], a[8]);
        m.translate(-bone.pivot.x, -bone.pivot.y, -bone.pivot.z);
        done.put(name, m);
        return new Matrix4f(m);
    }

    /** 在 lefthand_pos / righthand_pos 上挂玩家皮肤的手臂(含袖子外层) */
    private static void arm(Model model, Matrix4f view, Map<String, Matrix4f> matrices, List<float[]> out,
                            String name, boolean right, boolean slim) {
        Model.Bone bone = model.bones.get(name);
        if (bone == null) return;
        float width = slim ? 3F : 4F;
        float x = (slim ? 5.5F : 6F) * (right ? -1 : 1);
        Matrix4f m = new Matrix4f(view).mul(matrices.get(name))
                .translate(bone.pivot).translate(x, 6F, 0F).rotateZ((float) Math.PI);
        for (int layer = 0; layer < 2; layer++) {
            float u = right ? 40 : layer == 0 ? 32 : 48;
            float v = right ? (layer == 0 ? 16 : 32) : 48;
            float grow = layer * 0.25F;
            Map<String, float[]> faces = new HashMap<>();
            Model.boxUv(faces, u, v, width, 12, 4, false);
            List<Model.Quad> quads = new ArrayList<>();
            Model.box(new Vector3f(-width / 2 - grow, -6 - grow, -2 - grow),
                    new Vector3f(width / 2 + grow, 6 + grow, 2 + grow), faces, new Matrix4f(), quads);
            for (Model.Quad quad : quads) emit(out, m, quad, 64, 64);
        }
    }

    private static void emit(List<float[]> out, Matrix4f m, Model.Quad quad, float width, float height) {
        for (int i = 0; i < 4; i++) {
            Vector3f p = m.transformPosition(new Vector3f(quad.corners()[i]));
            out.add(new float[] {p.x, p.y, p.z, quad.uv()[i * 2] / width, quad.uv()[i * 2 + 1] / height});
        }
    }

    private static boolean pass(RenderTarget main, GpuBuffer buffer, List<float[]> vertices,
                                GpuTextureView texture, boolean clearDepth) {
        int count = Math.min(vertices.size(), MAX_VERTICES);
        if (count == 0) return false;
        try (var map = buffer.map(false, true)) {
            ByteBuffer data = map.data();
            for (int i = 0; i < count; i++) {
                for (float f : vertices.get(i)) data.putFloat(f);
            }
        }
        var encoder = RenderSystem.getDevice().createCommandEncoder();
        // 深度是反向的:清成 0,越近数值越大
        try (RenderPass pass = encoder.createRenderPass(() -> "gunskin", main.getColorTextureView(),
                Optional.empty(), main.getDepthTextureView(),
                clearDepth ? OptionalDouble.of(0.0) : OptionalDouble.empty())) {
            pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
            pass.setUniform("GunInfo", info);
            pass.setUniform("Tex", texture, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
            int indexCount = count / 4 * 6;
            var indices = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
            GpuBuffer indexBuffer = indices.getBuffer(indexCount);
            pass.setVertexBuffer(0, buffer.slice());
            pass.setIndexBuffer(indexBuffer, indices.type());
            pass.drawIndexed(indexCount, 1, 0, 0, 0);
        }
        return true;
    }

    private static void ensure() {
        if (pipeline != null) return;
        // 用法标志 130 = uniform + 可写, 34 = 顶点 + 可写
        info = RenderSystem.getDevice().createBuffer(() -> "gunskin info", 130, 16);
        gunVertices = RenderSystem.getDevice().createBuffer(() -> "gunskin gun", 34, MAX_VERTICES * STRIDE);
        armVertices = RenderSystem.getDevice().createBuffer(() -> "gunskin arms", 34, 96 * STRIDE);
        pipeline = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("gunskin", "pipeline/gun"))
                .withVertexShader(Identifier.fromNamespaceAndPath("gunskin", "core/gun"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("gunskin", "program/gun"))
                .withBindGroupLayout(BindGroupLayout.builder()
                        .withUniform("GunInfo", UniformType.UNIFORM_BUFFER)
                        .withUniform("Tex", UniformType.COMBINED_IMAGE_SAMPLER)
                        .build())
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
                .withPrimitiveTopology(PrimitiveTopology.QUADS)
                .withDepthStencilState(new DepthStencilState(CompareOp.GREATER_THAN_OR_EQUAL, true))
                .withCull(false)
                .withColorTargetState(ColorTargetState.DEFAULT)
                .build();
    }
}

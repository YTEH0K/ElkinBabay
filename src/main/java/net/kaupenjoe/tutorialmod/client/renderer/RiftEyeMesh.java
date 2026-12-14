package net.kaupenjoe.tutorialmod.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.kaupenjoe.tutorialmod.entity.custom.OpenedRiftEntity;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

// Геометрия открываемого разлома. Все слои используют один и тот же кадр.
final class RiftEyeMesh {
    private static final float LENGTH = (float) OpenedRiftEntity.HALF_LENGTH;
    private static final float HEIGHT = (float) OpenedRiftEntity.HALF_HEIGHT;
    private static final float DEPTH = (float) OpenedRiftEntity.HALF_DEPTH;
    private static final int SEGMENTS = 48;
    private static final int SIDES = 16;
    private static final int SIZE = (SEGMENTS + 1) * SIDES;

    private record Ring(float x, float profile, float amplitude) {}
    private static final Ring[] RINGS = new Ring[SEGMENTS + 1];
    private static final float[] COS = new float[SIDES];
    private static final float[] SIN = new float[SIDES];
    private static final Vec3[] NORMALS = new Vec3[SIZE];

    static {
        for (int j = 0; j < SIDES; j++) {
            double angle = 2.0D * Math.PI * j / SIDES;
            COS[j] = (float) Math.cos(angle);
            SIN[j] = (float) Math.sin(angle);
        }
        double step = 2.0D * LENGTH / SEGMENTS;
        for (int i = 0; i <= SEGMENTS; i++) {
            float x = LENGTH * (2.0F * i / SEGMENTS - 1.0F);
            float profile = (float) OpenedRiftEntity.eyeProfile(x);
            // Уголки и середина неподвижны по высоте. Волны затухают у границ рамки.
            float amplitude = Math.min(0.21F, 0.8F * Math.min(profile, 1.0F - profile));
            RINGS[i] = new Ring(x, profile, amplitude);
            double slope = (OpenedRiftEntity.eyeProfile(x + step)
                    - OpenedRiftEntity.eyeProfile(x - step)) / (2.0D * step);
            for (int j = 0; j < SIDES; j++) {
                NORMALS[i * SIDES + j] = profile == 0.0F
                        ? new Vec3(Math.signum(x), 0, 0)
                        : new Vec3(-slope, COS[j] / HEIGHT, SIN[j] / DEPTH).normalize();
            }
        }
    }

    private record Detail(int step, int sideStep, int[] indices) {
        private Detail(int step, int sideStep) {
            this(step, sideStep, quads(step, sideStep));
        }
    }

    private static final Detail NEAR = new Detail(1, 1);
    private static final Detail MEDIUM = new Detail(2, 2);
    private static final Detail FAR = new Detail(4, 2);

    private static int[] quads(int step, int sideStep) {
        int[] indices = new int[4 * (SEGMENTS / step) * (SIDES / sideStep)];
        int k = 0;
        for (int i = 0; i < SEGMENTS; i += step) {
            for (int j = 0; j < SIDES; j += sideStep) {
                int next = (j + sideStep) % SIDES;
                indices[k++] = i * SIDES + j;
                indices[k++] = i * SIDES + next;
                indices[k++] = (i + step) * SIDES + next;
                indices[k++] = (i + step) * SIDES + j;
            }
        }
        return indices;
    }

    // Буферы выделяются один раз на разлом, а не для каждой вершины каждого слоя.
    private final float[] y = new float[SIZE];
    private final float[] z = new float[SIZE];
    private final float[] u = new float[SEGMENTS + 1];
    private final float[] v = new float[SIZE];
    private Detail detail;

    void update(float age, float phase, double distanceSquared) {
        detail = distanceSquared < 48 * 48 ? NEAR : distanceSquared < 112 * 112 ? MEDIUM : FAR;
        float beat = Mth.sin(age * 0.093F + phase);
        float uScroll = age * 0.00035F;
        float vScroll = age * 0.00020F;

        for (int i = 0; i <= SEGMENTS; i += detail.step) {
            Ring ring = RINGS[i];
            float x = ring.x;
            float wave = Mth.sin(x * 1.55F - age * 0.103F + phase);
            float counterWave = Mth.sin(x * 2.36F + age * 0.071F - phase);
            float shift = ring.amplitude * (0.44F * wave + 0.18F * counterWave);
            float radius = HEIGHT * ring.profile + ring.amplitude
                    * (0.22F * beat + 0.16F * Mth.sin(x * 2.8F - age * 0.141F + phase));
            float depth = DEPTH * ring.profile * (1.0F + 0.08F * beat);
            float drift = 0.055F * ring.profile * counterWave;
            u[i] = Mth.frac(0.5F + 0.45F * x / LENGTH + uScroll);
            for (int j = 0; j < SIDES; j += detail.sideStep) {
                int k = i * SIDES + j;
                y[k] = shift + radius * COS[j];
                z[k] = drift + depth * SIN[j];
                v[k] = Mth.frac(0.5F + 0.45F * y[k] / HEIGHT + vScroll);
            }
        }
    }

    void drawPortal(PoseStack.Pose pose, VertexConsumer out) {
        int[] indices = detail.indices;
        for (int k : indices) {
            out.addVertex(pose, RINGS[k / SIDES].x, y[k], z[k]);
        }
        // Обратная сторона остаётся видимой при входе в разлом.
        for (int i = indices.length - 1; i >= 0; i--) {
            int k = indices[i];
            out.addVertex(pose, RINGS[k / SIDES].x, y[k], z[k]);
        }
    }

    void drawSurface(PoseStack.Pose pose, VertexConsumer out) {
        drawLayer(pose, out, detail.indices, 1.0F, 0.0F, 190, 225, 205, 255);
    }

    void drawFog(PoseStack.Pose pose, VertexConsumer out, float pulse, float breathing) {
        int[] indices = detail == NEAR ? MEDIUM.indices : FAR.indices;
        float offset = DEPTH * breathing;
        drawLayer(pose, out, indices, pulse, offset * 1.25F, 14, 135, 130, 180);
        drawLayer(pose, out, indices, pulse, offset * 0.75F, 24, 160, 145, 210);
        drawLayer(pose, out, indices, pulse, offset * 0.25F, 40, 195, 180, 235);
    }

    private void drawLayer(PoseStack.Pose pose, VertexConsumer out, int[] indices,
                           float pulse, float offset, int alpha, int red, int green, int blue) {
        float sx = pulse * (1.0F + offset / LENGTH);
        float sy = pulse * (1.0F + offset / HEIGHT);
        float sz = pulse * (1.0F + offset / DEPTH);
        for (int k : indices) {
            int i = k / SIDES;
            Vec3 normal = NORMALS[k];
            out.addVertex(pose, RINGS[i].x * sx, y[k] * sy, z[k] * sz)
                    .setColor(red, green, blue, alpha)
                    .setUv(u[i], v[k])
                    .setOverlay(OverlayTexture.NO_OVERLAY)
                    .setLight(LightTexture.FULL_BRIGHT)
                    .setNormal(pose, (float) normal.x, (float) normal.y, (float) normal.z);
        }
    }
}

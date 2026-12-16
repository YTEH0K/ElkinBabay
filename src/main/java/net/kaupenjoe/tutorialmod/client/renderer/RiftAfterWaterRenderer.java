
package net.kaupenjoe.tutorialmod.client.renderer;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.entity.custom.RiftEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.kaupenjoe.tutorialmod.entity.custom.AggressiveRiftEntity;
import net.minecraft.world.entity.Entity;
import net.kaupenjoe.tutorialmod.entity.custom.OpenedRiftEntity;
import net.kaupenjoe.tutorialmod.entity.custom.FixedRiftEntity;
import net.kaupenjoe.tutorialmod.entity.custom.ReturnRiftEntity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

@EventBusSubscriber(
        modid = TutorialMod.MOD_ID,
        bus = EventBusSubscriber.Bus.GAME,
        value = Dist.CLIENT
)
public final class RiftAfterWaterRenderer {


    private static final ResourceLocation END_PORTAL_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(
                    "minecraft",
                    "textures/entity/end_portal.png"
            );
    private static final RiftSdfMesher.Mesh POCKET_MESH = createPocketMesh();
    private static final int SEGMENTS = 30;
    private static final int SIDES = 16;
    private static final int BRANCH_SEGMENTS = 14;
    private static final int BRANCH_SIDES = 10;

    private static final Map<UUID, RiftGeometry> GEOMETRY_CACHE =
            new HashMap<>();


    private static ClientLevel cachedLevel;

    private RiftAfterWaterRenderer() {
    }


    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }

        Minecraft minecraft = Minecraft.getInstance();

        if (minecraft.level == null || event.getPoseStack() == null) {
            return;
        }

        if (cachedLevel != minecraft.level) {
            GEOMETRY_CACHE.clear();
            cachedLevel = minecraft.level;
        }

        PoseStack poseStack = event.getPoseStack();
        Vec3 cameraPos = event.getCamera().getPosition();

        float partialTick =
                event.getPartialTick().getGameTimeDeltaPartialTick(false);

        RenderType portalRenderType = RenderType.endPortal();

        RenderType surfaceRenderType =
                RenderType.entityTranslucent(END_PORTAL_TEXTURE);

        MultiBufferSource.BufferSource buffers =
                minecraft.renderBuffers().bufferSource();

        Set<UUID> activeRifts = new HashSet<>();
        List<Entity> visibleRifts = new ArrayList<>();

        // Собираем все видимые разломы.
        for (var entity : minecraft.level.entitiesForRendering()) {
            if (!(entity instanceof RiftEntity)
                    && !(entity instanceof AggressiveRiftEntity)) {
                continue;
            }

            if (!entity.isAlive()) {
                continue;
            }

            UUID uuid = entity.getUUID();
            activeRifts.add(uuid);

            double distanceSquared = entity.distanceToSqr(cameraPos.x, cameraPos.y, cameraPos.z);
            if (distanceSquared > 256.0 * 256.0) {
                continue;
            }

            // Оставляем запас для дымки и вращающихся ветвей естественных разломов.
            double margin = entity instanceof FixedRiftEntity ? 0.25D : 5.0D;
            if (event.getFrustum() != null
                    && !event.getFrustum().isVisible(entity.getBoundingBox().inflate(margin))) {
                continue;
            }

            // The shape can arrive in a synced data packet after the entity itself.
            boolean pocket = entity instanceof ReturnRiftEntity portal && portal.isPocket();
            RiftGeometry geometry = GEOMETRY_CACHE.get(uuid);
            if (geometry == null || pocket != (geometry.mesh == POCKET_MESH)) {
                geometry = generateGeometry(uuid, entity, pocket);
                GEOMETRY_CACHE.put(uuid, geometry);
            }

            if (geometry.eye != null) {
                geometry.eye.update(entity.tickCount + partialTick, geometry.phase, distanceSquared);
            }
            visibleRifts.add(entity);
        }

        GEOMETRY_CACHE.keySet().retainAll(activeRifts);
        if (visibleRifts.isEmpty()) {
            return;
        }

        // PASS 0: внешняя энергетическая дымка.
        RenderType fogRenderType = RiftFogRenderTypes.ADDITIVE_FOG;

        VertexConsumer fogVertices = null;

        for (Entity rift : visibleRifts) {
            if (rift instanceof FixedRiftEntity) {
                continue;
            }
            if (fogVertices == null) {
                fogVertices = buffers.getBuffer(fogRenderType);
            }

            boolean aggressive = rift instanceof AggressiveRiftEntity;

            RiftGeometry geometry = GEOMETRY_CACHE.get(rift.getUUID());

            double x = Mth.lerp(partialTick, rift.xo, rift.getX());
            double y = Mth.lerp(partialTick, rift.yo, rift.getY());
            double z = Mth.lerp(partialTick, rift.zo, rift.getZ());

            float age = rift.tickCount + partialTick;

            float pulse = pulse(age);

            poseStack.pushPose();

            poseStack.translate(
                    x - cameraPos.x,
                    y - cameraPos.y,
                    z - cameraPos.z
            );

            poseStack.translate(
                    0.0D,
                    rift.getBbHeight() / 2.0D,
                    0.0D
            );

            poseStack.mulPose(Axis.YP.rotationDegrees(geometry.rotationOffset + age * 0.10F));

            drawFogLayers(
                    poseStack,
                    fogVertices,
                    geometry,
                    pulse,
                    age,
                    aggressive
            );

            poseStack.popPose();
        }

        if (fogVertices != null) {
            buffers.endBatch(fogRenderType);
        }

        // PASS 1: внутренняя оболочка портала.
        VertexConsumer portalVertices =
                buffers.getBuffer(portalRenderType);

        for (Entity rift : visibleRifts) {
            boolean aggressive = rift instanceof AggressiveRiftEntity;

            RiftGeometry geometry = GEOMETRY_CACHE.get(rift.getUUID());

            double x = Mth.lerp(partialTick, rift.xo, rift.getX());
            double y = Mth.lerp(partialTick, rift.yo, rift.getY());
            double z = Mth.lerp(partialTick, rift.zo, rift.getZ());

            float age = rift.tickCount + partialTick;

            float pulse = geometry.eye == null ? pulse(age) : 1.0F;

            poseStack.pushPose();

            poseStack.translate(
                    x - cameraPos.x,
                    y - cameraPos.y,
                    z - cameraPos.z
            );

            poseStack.translate(
                    0.0D,
                    rift.getBbHeight() / 2.0D,
                    0.0D
            );

            orientRift(poseStack, rift, geometry, age);

            if (geometry.eye != null) {
                geometry.eye.drawPortal(poseStack.last(), portalVertices);
            } else {
                drawSdfPortal(poseStack, portalVertices, geometry.mesh, pulse, age);
            }

            poseStack.popPose();
        }

        // Важно: завершаем первый буфер до получения второго.
        buffers.endBatch(portalRenderType);

        // PASS 2: внешняя текстурированная оболочка.
        VertexConsumer surfaceVertices =
                buffers.getBuffer(surfaceRenderType);

        for (Entity rift : visibleRifts) {
            boolean aggressive = rift instanceof AggressiveRiftEntity;

            RiftGeometry geometry = GEOMETRY_CACHE.get(rift.getUUID());

            double x = Mth.lerp(partialTick, rift.xo, rift.getX());
            double y = Mth.lerp(partialTick, rift.yo, rift.getY());
            double z = Mth.lerp(partialTick, rift.zo, rift.getZ());

            float age = rift.tickCount + partialTick;

            float pulse = geometry.eye == null ? pulse(age) : 1.0F;

            poseStack.pushPose();

            poseStack.translate(
                    x - cameraPos.x,
                    y - cameraPos.y,
                    z - cameraPos.z
            );

            poseStack.translate(
                    0.0D,
                    rift.getBbHeight() / 2.0D,
                    0.0D
            );

            orientRift(poseStack, rift, geometry, age);


            if (geometry.eye != null) {
                geometry.eye.drawSurface(poseStack.last(), surfaceVertices);
            } else if (aggressive) {
                drawSdfTextured(
                        poseStack,
                        surfaceVertices,
                        geometry.mesh,
                        pulse,
                        0.0F,
                        190,
                        255, 75, 55,
                        age
                );
            } else {
                drawSdfTextured(
                        poseStack,
                        surfaceVertices,
                        geometry.mesh,
                        pulse,
                        0.0F,
                        190,
                        225, 205, 255,
                        age
                );
            }


            for (RiftPath branch : geometry.branches) {
                drawPathTextured(
                        poseStack,
                        surfaceVertices,
                        branch,
                        BRANCH_SIDES,
                        pulse,
                        age,
                        1.0F,
                        170
                );
            }

            poseStack.popPose();
        }

        buffers.endBatch(surfaceRenderType);
    }


    private static void orientRift(PoseStack pose, Entity rift, RiftGeometry geometry, float age) {
        if (rift instanceof ReturnRiftEntity portal) {
            switch (portal.axis()) {
                case X -> pose.mulPose(Axis.YP.rotationDegrees(90));
                case Y -> pose.mulPose(Axis.XP.rotationDegrees(90));
            }
            if (portal.isPocket()) {
                // Keep the curved silhouette facing the direction of the cast.
                pose.mulPose(Axis.ZP.rotationDegrees(12.0F * Mth.sin(geometry.phase)));
                pose.mulPose(Axis.YP.rotationDegrees(18.0F * Mth.cos(geometry.phase)));
                return;
            }
            pose.scale((float) (ReturnRiftEntity.RADIUS / OpenedRiftEntity.HALF_LENGTH),
                    (float) (ReturnRiftEntity.RADIUS / OpenedRiftEntity.HALF_HEIGHT),
                    (float) (ReturnRiftEntity.HALF_DEPTH / OpenedRiftEntity.HALF_DEPTH));
        } else if (geometry.eye == null) {
            pose.mulPose(Axis.YP.rotationDegrees(geometry.rotationOffset + age * 0.10F));
        }
    }

    // Fuse the curled body and a short spur once, using the natural rift surface.
    // The animation below moves vertices without rebuilding the distance field.
    private static RiftSdfMesher.Mesh createPocketMesh() {
        var body = pocketPath(new Vec3[]{
                new Vec3( 0.34,  0.98,  0.04),
                new Vec3( 0.17,  0.67, -0.07),
                new Vec3(-0.19,  0.35, -0.12),
                new Vec3(-0.30,  0.03, -0.03),
                new Vec3(-0.19, -0.28,  0.12),
                new Vec3( 0.12, -0.54,  0.18),
                new Vec3( 0.25, -0.85,  0.07)
        }, new float[]{0.32F, 0.39F, 0.52F, 0.62F, 0.48F, 0.41F, 0.43F}, 0.6F);
        var spur = pocketPath(new Vec3[]{
                new Vec3(0.10, -0.55,  0.12),
                new Vec3(0.49, -0.54, -0.10),
                new Vec3(0.73, -0.40, -0.34)
        }, new float[]{0.31F, 0.23F, 0.13F}, 1.9F);
        return RiftSdfMesher.build(List.of(body, spur), 0.17D);
    }

    private static RiftSdfMesher.PathData pocketPath(Vec3[] centers, float[] radii, float twist) {
        RiftPath path = new RiftPath(centers.length);
        System.arraycopy(centers, 0, path.centers, 0, centers.length);
        buildFrames(path);
        return new RiftSdfMesher.PathData(centers, radii, path.normals, path.binormals, twist);
    }

    private static float pulse(float age) {
        return 1.0F + Mth.sin(age * 0.08F) * 0.035F;
    }

    private static RiftGeometry generateGeometry(UUID uuid, Entity entity, boolean pocket) {
        long seed =
                uuid.getMostSignificantBits()
                        ^ Long.rotateLeft(
                        uuid.getLeastSignificantBits(),
                        23
                );

        Random random = new Random(seed);

        RiftGeometry geometry = new RiftGeometry();

        geometry.phase = random.nextFloat() * Mth.TWO_PI;
        geometry.rotationOffset = random.nextFloat() * 360.0F;

        if (pocket) {
            geometry.mesh = POCKET_MESH;
            return geometry;
        }

        if (entity instanceof FixedRiftEntity) {
            geometry.eye = new RiftEyeMesh();
            return geometry;
        }

        Vec3[] mainControls = generateMainControls(random, entity.getBbHeight());
        float maxRadius = Math.min(0.82F, entity.getBbWidth() * 0.27F);

        geometry.mainPath = createPath(
                random,
                mainControls,
                SEGMENTS,
                maxRadius * 0.58F,
                maxRadius,
                false
        );

        // Иногда создаём одну или две дополнительные ветви.
        if (random.nextFloat() < 0.70F) {
            int branchCount = 1 + random.nextInt(2);

            for (int i = 0; i < branchCount; i++) {
                Vec3[] branchControls = generateBranchControls(
                        random,
                        geometry.mainPath
                );

                RiftPath branch = createPath(
                        random,
                        branchControls,
                        BRANCH_SEGMENTS,
                        0.15F,
                        0.36F,
                        true
                );

                geometry.branches.add(branch);
            }
        }
// Собираем все трубки в один набор исходных данных.
        List<RiftSdfMesher.PathData> sdfPaths = new ArrayList<>();

        sdfPaths.add(new RiftSdfMesher.PathData(
                geometry.mainPath.centers,
                geometry.mainPath.radii,
                geometry.mainPath.normals,
                geometry.mainPath.binormals,
                geometry.mainPath.twistOffset
        ));

        for (RiftPath branch : geometry.branches) {
            sdfPaths.add(new RiftSdfMesher.PathData(
                    branch.centers,
                    branch.radii,
                    branch.normals,
                    branch.binormals,
                    branch.twistOffset
            ));
        }

// Вместо нескольких отдельных трубок получаем одну поверхность.
        geometry.mesh = RiftSdfMesher.build(sdfPaths);

        return geometry;
    }

    private static Vec3[] generateMainControls(
            Random random,
            float entityHeight
    ) {
        int controlCount = 6;

        Vec3[] controls = new Vec3[controlCount];

        Vec3 axis = randomDirection(random);

        Vec3 reference = Math.abs(axis.y) < 0.85D
                ? new Vec3(0, 1, 0)
                : new Vec3(1, 0, 0);

        Vec3 side = axis.cross(reference).normalize();
        Vec3 up = axis.cross(side).normalize();

        float halfLength = Math.min(
                entityHeight * 0.38F,
                1.25F + 0.25F * (float) Math.abs(axis.y)
        );

        float phase = random.nextFloat() * Mth.TWO_PI;

        for (int i = 0; i < controlCount; i++) {
            float t = i / (float) (controlCount - 1);

            double longitudinal =
                    -halfLength + 2.0D * halfLength * t;

            float envelope = Mth.sin(t * Mth.PI);

            float sideOffset =
                    (float) random.nextGaussian() * 0.36F * envelope
                            + Mth.sin(t * Mth.TWO_PI + phase)
                            * 0.22F * envelope;

            float upOffset =
                    (float) random.nextGaussian() * 0.36F * envelope
                            + Mth.cos(t * Mth.TWO_PI + phase)
                            * 0.22F * envelope;

            controls[i] = axis.scale(longitudinal)
                    .add(side.scale(sideOffset))
                    .add(up.scale(upOffset));
        }

        return controls;
    }

    private static Vec3[] generateBranchControls(
            Random random,
            RiftPath mainPath
    ) {
        int attachIndex = 6 + random.nextInt(
                mainPath.centers.length - 12
        );

        Vec3 start = mainPath.centers[attachIndex];

        Vec3 tangent = getTangent(
                mainPath.centers,
                attachIndex
        ).normalize();

        Vec3 direction = randomDirection(random);

        // Направление ветви должно отличаться от направления основной линии.
        direction = direction.subtract(
                tangent.scale(direction.dot(tangent))
        );

        if (direction.lengthSqr() < 0.001D) {
            direction = tangent.cross(new Vec3(0, 1, 0));

            if (direction.lengthSqr() < 0.001D) {
                direction = tangent.cross(new Vec3(1, 0, 0));
            }
        }

        direction = direction.normalize();

        if (random.nextBoolean()) {
            direction = direction.scale(-1.0D);
        }

        double length = 0.65D + random.nextDouble() * 0.65D;

        Vec3 middle = start
                .add(direction.scale(length * 0.58D))
                .add(tangent.scale(
                        (random.nextDouble() - 0.5D) * 0.20D
                ));

        Vec3 end = start
                .add(direction.scale(length))
                .add(tangent.scale(
                        (random.nextDouble() - 0.5D) * 0.28D
                ));

        return new Vec3[]{
                start,
                start.lerp(middle, 0.45D),
                middle,
                end
        };
    }

    private static RiftPath createPath(
            Random random,
            Vec3[] controls,
            int segments,
            float minRadius,
            float maxRadius,
            boolean branch
    ) {
        RiftPath path = new RiftPath(segments);

        float[] radiusControls = new float[controls.length];

        for (int i = 0; i < radiusControls.length; i++) {
            float radius = minRadius
                    + random.nextFloat() * (maxRadius - minRadius);

            if (i == 0 || i == radiusControls.length - 1) {
                radius *= 0.70F + random.nextFloat() * 0.20F;
            }

            radiusControls[i] = radius;
        }

        for (int i = 0; i < segments; i++) {
            float t = i / (float) (segments - 1);

            path.centers[i] = sampleCurve(controls, t);

            float radius = sampleScalarCurve(radiusControls, t);

            float taper;

            if (branch) {
                taper = 1.0F - t * 0.72F;
            } else {
                taper = 0.78F + 0.22F * Mth.sin(t * Mth.PI);
            }

            path.radii[i] = Math.max(
                    minRadius * 0.35F,
                    Math.min(maxRadius, radius * taper)
            );
        }

        path.twistOffset = random.nextFloat() * Mth.TWO_PI;

        buildFrames(path);

        return path;
    }


    private static Vec3 sampleCurve(Vec3[] controls, double t) {
        double position = t * (controls.length - 1);

        int segment = Math.min(
                (int) Math.floor(position),
                controls.length - 2
        );

        double localT = position - segment;

        Vec3 p0 = controls[Math.max(0, segment - 1)];
        Vec3 p1 = controls[segment];
        Vec3 p2 = controls[segment + 1];
        Vec3 p3 = controls[
                Math.min(controls.length - 1, segment + 2)
                ];

        return catmullRom(p0, p1, p2, p3, localT);
    }

    private static float sampleScalarCurve(float[] controls, float t) {
        float position = t * (controls.length - 1);

        int segment = Math.min(
                (int) Math.floor(position),
                controls.length - 2
        );

        float localT = position - segment;

        float p0 = controls[Math.max(0, segment - 1)];
        float p1 = controls[segment];
        float p2 = controls[segment + 1];
        float p3 = controls[
                Math.min(controls.length - 1, segment + 2)
                ];

        float t2 = localT * localT;
        float t3 = t2 * localT;

        return 0.5F * (
                2.0F * p1
                        + (-p0 + p2) * localT
                        + (2.0F * p0 - 5.0F * p1
                        + 4.0F * p2 - p3) * t2
                        + (-p0 + 3.0F * p1
                        - 3.0F * p2 + p3) * t3
        );
    }

    private static Vec3 catmullRom(
            Vec3 p0,
            Vec3 p1,
            Vec3 p2,
            Vec3 p3,
            double t
    ) {
        double t2 = t * t;
        double t3 = t2 * t;

        return p1.scale(2.0D)
                .add(p2.subtract(p0).scale(t))
                .add(
                        p0.scale(2.0D)
                                .subtract(p1.scale(5.0D))
                                .add(p2.scale(4.0D))
                                .subtract(p3)
                                .scale(t2)
                )
                .add(
                        p0.scale(-1.0D)
                                .add(p1.scale(3.0D))
                                .subtract(p2.scale(3.0D))
                                .add(p3)
                                .scale(t3)
                )
                .scale(0.5D);
    }

    private static void buildFrames(RiftPath path) {
        Vec3 previousTangent = null;
        Vec3 previousNormal = null;

        for (int i = 0; i < path.centers.length; i++) {
            Vec3 tangent = getTangent(path.centers, i);

            if (tangent.lengthSqr() < 0.000001D) {
                tangent = previousTangent != null
                        ? previousTangent
                        : new Vec3(0, 1, 0);
            }

            tangent = tangent.normalize();

            Vec3 normal;

            if (previousTangent == null) {
                Vec3 reference = Math.abs(tangent.y) < 0.85D
                        ? new Vec3(0, 1, 0)
                        : new Vec3(1, 0, 0);

                normal = tangent.cross(reference).normalize();
            } else {
                Vec3 axis = previousTangent.cross(tangent);

                double axisLength = axis.length();
                double dot = Mth.clamp(
                        (float) previousTangent.dot(tangent),
                        -1.0F,
                        1.0F
                );

                normal = previousNormal;

                // При почти противоположных направлениях
                // избегаем вращения вокруг нестабильной оси.
                if (dot > -0.95D && axisLength > 0.000001D) {
                    axis = axis.scale(1.0D / axisLength);

                    double angle = Math.atan2(axisLength, dot);

                    normal = rotateAroundAxis(
                            normal,
                            axis,
                            angle
                    );
                }

                normal = normal.subtract(
                        tangent.scale(normal.dot(tangent))
                );

                if (normal.lengthSqr() < 0.000001D) {
                    Vec3 reference = Math.abs(tangent.y) < 0.85D
                            ? new Vec3(0, 1, 0)
                            : new Vec3(1, 0, 0);

                    normal = tangent.cross(reference);
                }

                normal = normal.normalize();
            }

            Vec3 binormal = tangent.cross(normal).normalize();

            path.normals[i] = normal;
            path.binormals[i] = binormal;

            previousTangent = tangent;
            previousNormal = normal;
        }
    }

    private static Vec3 rotateAroundAxis(
            Vec3 vector,
            Vec3 axis,
            double angle
    ) {
        double cos = Math.cos(angle);
        double sin = Math.sin(angle);

        return vector.scale(cos)
                .add(axis.cross(vector).scale(sin))
                .add(
                        axis.scale(
                                axis.dot(vector) * (1.0D - cos)
                        )
                );
    }

    private static Vec3 getTangent(Vec3[] centers, int index) {
        if (index == 0) {
            return centers[1].subtract(centers[0]);
        }

        if (index == centers.length - 1) {
            return centers[index].subtract(centers[index - 1]);
        }

        return centers[index + 1].subtract(centers[index - 1]);
    }

    private static Vec3 randomPoint(
            Random random,
            float maxX,
            float maxY,
            float maxZ
    ) {
        return new Vec3(
                (random.nextDouble() * 2.0D - 1.0D) * maxX,
                (random.nextDouble() * 2.0D - 1.0D) * maxY,
                (random.nextDouble() * 2.0D - 1.0D) * maxZ
        );
    }

    private static Vec3 randomDirection(Random random) {
        Vec3 direction = new Vec3(
                random.nextGaussian(),
                random.nextGaussian(),
                random.nextGaussian()
        );

        return direction.normalize();
    }

    private static Vec3 clampPoint(
            Vec3 point,
            float maxX,
            float maxY,
            float maxZ
    ) {
        return new Vec3(
                Mth.clamp(point.x, -maxX, maxX),
                Mth.clamp(point.y, -maxY, maxY),
                Mth.clamp(point.z, -maxZ, maxZ)
        );
    }

    private static void drawPath(
            PoseStack poseStack,
            VertexConsumer vertices,
            RiftPath path,
            int sides,
            float pulse,
            float age,
            float radiusScale
    ) {
        PoseStack.Pose pose = poseStack.last();

        for (int ring = 0; ring < path.centers.length - 1; ring++) {
            for (int side = 0; side < sides; side++) {

                Vec3 a = getPoint(
                        path, ring, side, sides,
                        pulse, age, radiusScale
                );

                Vec3 b = getPoint(
                        path, ring, side + 1, sides,
                        pulse, age, radiusScale
                );

                Vec3 c = getPoint(
                        path, ring + 1, side + 1, sides,
                        pulse, age, radiusScale
                );

                Vec3 d = getPoint(
                        path, ring + 1, side, sides,
                        pulse, age, radiusScale
                );

                emitQuad(vertices, pose, a, b, c, d);
                emitQuad(vertices, pose, d, c, b, a);
            }
        }
    }

    private static Vec3 getPoint(
            RiftPath path,
            int ring,
            int side,
            int sides,
            float pulse,
            float age,
            float radiusScale
    ) {
        float angle =
                side / (float) sides * Mth.TWO_PI
                        + ring * 0.08F
                        + age * 0.012F
                        + path.twistOffset;

        float cos = Mth.cos(angle);
        float sin = Mth.sin(angle);

        // Неровности по окружности трубки.
        float irregularity =
                1.0F
                        + Mth.sin(angle * 3.0F + ring * 0.47F) * 0.11F
                        + Mth.cos(angle * 5.0F - ring * 0.29F) * 0.045F;

        float radius =
                path.radii[ring]
                        * radiusScale
                        * pulse
                        * irregularity;

        Vec3 radialOffset =
                path.normals[ring].scale(cos * radius)
                        .add(path.binormals[ring].scale(sin * radius));

        return path.centers[ring].add(radialOffset);
    }


    private static void emitQuad(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            Vec3 a,
            Vec3 b,
            Vec3 c,
            Vec3 d
    ) {
        vertices.addVertex(pose, (float) a.x, (float) a.y, (float) a.z);
        vertices.addVertex(pose, (float) b.x, (float) b.y, (float) b.z);
        vertices.addVertex(pose, (float) c.x, (float) c.y, (float) c.z);
        vertices.addVertex(pose, (float) d.x, (float) d.y, (float) d.z);
    }


    private static final class RiftGeometry {
        private RiftPath mainPath;
        private final List<RiftPath> branches = new ArrayList<>();

        private float rotationOffset;
        private float phase;
        private RiftSdfMesher.Mesh mesh;
        private RiftEyeMesh eye;
    }

    private static final class RiftPath {
        private final Vec3[] centers;
        private final float[] radii;
        private final Vec3[] normals;
        private final Vec3[] binormals;

        private float twistOffset;

        private RiftPath(int segments) {
            centers = new Vec3[segments];
            radii = new float[segments];
            normals = new Vec3[segments];
            binormals = new Vec3[segments];
        }
    }

    private static void drawPathTextured(
            PoseStack poseStack,
            VertexConsumer vertices,
            RiftPath path,
            int sides,
            float pulse,
            float age,
            float radiusScale,
            int alpha
    ) {
        drawPathTextured(
                poseStack,
                vertices,
                path,
                sides,
                pulse,
                age,
                radiusScale,
                alpha,
                225, 205, 255
        );
    }

    private static void drawPathTextured(
            PoseStack poseStack,
            VertexConsumer vertices,
            RiftPath path,
            int sides,
            float pulse,
            float age,
            float radiusScale,
            int alpha,
            int red,
            int green,
            int blue
    ) {
        PoseStack.Pose pose = poseStack.last();

        for (int ring = 0; ring < path.centers.length - 1; ring++) {
            for (int side = 0; side < sides; side++) {

                Vec3 a = getPoint(
                        path, ring, side, sides,
                        pulse, age, radiusScale
                );

                Vec3 b = getPoint(
                        path, ring, side + 1, sides,
                        pulse, age, radiusScale
                );

                Vec3 c = getPoint(
                        path, ring + 1, side + 1, sides,
                        pulse, age, radiusScale
                );

                Vec3 d = getPoint(
                        path, ring + 1, side, sides,
                        pulse, age, radiusScale
                );

                Vec3 normalA = getRadialNormal(path, ring, side, sides, age);
                Vec3 normalB = getRadialNormal(path, ring, side + 1, sides, age);
                Vec3 normalC = getRadialNormal(path, ring + 1, side + 1, sides, age);
                Vec3 normalD = getRadialNormal(path, ring + 1, side, sides, age);

                float u0 = side / (float) sides;
                float u1 = (side + 1) / (float) sides;

                float v0 = ring / (float) (path.centers.length - 1);
                float v1 = (ring + 1) / (float) (path.centers.length - 1);

                emitTexturedVertex(
                        vertices, pose, a, normalA,
                        u0, v0, red, green, blue, alpha
                );

                emitTexturedVertex(
                        vertices, pose, b, normalB,
                        u1, v0, red, green, blue, alpha
                );

                emitTexturedVertex(
                        vertices, pose, c, normalC,
                        u1, v1, red, green, blue, alpha
                );

                emitTexturedVertex(
                        vertices, pose, d, normalD,
                        u0, v1, red, green, blue, alpha
                );
            }
        }
    }

    private static Vec3 getRadialNormal(
            RiftPath path,
            int ring,
            int side,
            int sides,
            float age
    ) {
        float angle =
                side / (float) sides * Mth.TWO_PI
                        + ring * 0.08F
                        + age * 0.012F
                        + path.twistOffset;

        float cos = Mth.cos(angle);
        float sin = Mth.sin(angle);

        return path.normals[ring].scale(cos)
                .add(path.binormals[ring].scale(sin))
                .normalize();
    }

    private static void emitTexturedVertex(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            Vec3 position,
            Vec3 normal,
            float u,
            float v,
            int red,
            int green,
            int blue,
            int alpha
    ) {
        vertices.addVertex(
                        pose,
                        (float) position.x,
                        (float) position.y,
                        (float) position.z
                )
                .setColor(red, green, blue, alpha)
                .setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(LightTexture.FULL_BRIGHT)
                .setNormal(
                        pose,
                        (float) normal.x,
                        (float) normal.y,
                        (float) normal.z
                );
    }

    private static final class RiftFogRenderTypes extends RenderStateShard {

        private static final RenderType ADDITIVE_FOG = RenderType.create(
                TutorialMod.MOD_ID + ":rift_additive_fog",
                DefaultVertexFormat.NEW_ENTITY,
                VertexFormat.Mode.QUADS,
                512,
                false,
                true,
                RenderType.CompositeState.builder()
                        .setShaderState(RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                        .setTextureState(
                                new RenderStateShard.TextureStateShard(
                                        END_PORTAL_TEXTURE,
                                        true,
                                        false
                                )
                        )
                        .setTransparencyState(ADDITIVE_TRANSPARENCY)
                        .setCullState(NO_CULL)
                        .setWriteMaskState(COLOR_WRITE)
                        .setLightmapState(LIGHTMAP)
                        .setOverlayState(OVERLAY)
                        .createCompositeState(false)
        );

        private RiftFogRenderTypes() {
            super("rift_fog", () -> {}, () -> {});
        }

    }


    private static void drawFogLayers(
            PoseStack poseStack,
            VertexConsumer vertices,
            RiftGeometry geometry,
            float pulse,
            float age,
            boolean aggressive
    ) {
        float breathing = 1.0F + Mth.sin(age * 0.035F + geometry.phase) * 0.035F;

        RiftSdfMesher.Mesh mesh = geometry.mesh;
        if (mesh == null || mesh.isEmpty()) {
            return;
        }

        // Расширяем единую поверхность вдоль её нормалей.
        // Это сохраняет форму объединённого разлома.
        float outerOffset =
                mesh.maxRadius * 1.25F * breathing;

        float middleOffset =
                mesh.maxRadius * 0.75F * breathing;

        float innerOffset =
                mesh.maxRadius * 0.25F * breathing;

        if (aggressive) {
            drawSdfTextured(
                    poseStack, vertices, mesh,
                    pulse, outerOffset, 14,
                    105, 8, 12, age
            );

            drawSdfTextured(
                    poseStack, vertices, mesh,
                    pulse, middleOffset, 24,
                    175, 18, 22, age
            );

            drawSdfTextured(
                    poseStack, vertices, mesh,
                    pulse, innerOffset, 40,
                    255, 65, 42, age
            );

            return;
        }

        // Обычный фиолетовый разлом.
        drawSdfTextured(
                poseStack, vertices, mesh,
                pulse, outerOffset, 14,
                135, 130, 180, age
        );

        drawSdfTextured(
                poseStack, vertices, mesh,
                pulse, middleOffset, 24,
                160, 145, 210, age
        );

        drawSdfTextured(
                poseStack, vertices, mesh,
                pulse, innerOffset, 40,
                195, 180, 235, age
        );
    }

    private static float pocketBend(RiftSdfMesher.Mesh mesh, float age) {
        return mesh == POCKET_MESH ? 0.064F * Mth.sin(age * 0.053F) : 0.0F;
    }

    // Both render passes must deform the same points, including shared triangle edges.
    private static Vec3 surfacePosition(Vec3 p, float pulse, float bend) {
        if (bend == 0.0F) return p.scale(pulse);
        return new Vec3(
                (p.x + bend * (p.y * p.y - 0.42)) * pulse,
                (p.y - bend * p.x * p.y) * pulse,
                (p.z + bend * p.x * p.y) * pulse
        );
    }

    private static void drawSdfPortal(
            PoseStack poseStack,
            VertexConsumer vertices,
            RiftSdfMesher.Mesh mesh,
            float pulse,
            float age
    ) {
        if (mesh == null || mesh.isEmpty()) {
            return;
        }

        PoseStack.Pose pose = poseStack.last();

        float bend = pocketBend(mesh, age);
        List<RiftSdfMesher.Vertex> meshVertices = mesh.vertices;

        for (int i = 0; i + 2 < meshVertices.size(); i += 3) {
            Vec3 a = surfacePosition(meshVertices.get(i).position(), pulse, bend);
            Vec3 b = surfacePosition(meshVertices.get(i + 1).position(), pulse, bend);
            Vec3 c = surfacePosition(meshVertices.get(i + 2).position(), pulse, bend);

            // Передняя сторона треугольника.
            emitQuad(vertices, pose, a, b, c, c);

            // Обратная сторона, чтобы портал был виден изнутри.
            emitQuad(vertices, pose, c, b, a, a);
        }
    }


    private static void drawSdfTextured(
            PoseStack poseStack,
            VertexConsumer vertices,
            RiftSdfMesher.Mesh mesh,
            float pulse,
            float normalOffset,
            int alpha,
            int red,
            int green,
            int blue,
            float age
    ) {
        if (mesh == null || mesh.isEmpty()) {
            return;
        }

        PoseStack.Pose pose = poseStack.last();

        float bend = pocketBend(mesh, age);
        List<RiftSdfMesher.Vertex> meshVertices = mesh.vertices;

        for (int i = 0; i + 2 < meshVertices.size(); i += 3) {
            RiftSdfMesher.Vertex a = meshVertices.get(i);
            RiftSdfMesher.Vertex b = meshVertices.get(i + 1);
            RiftSdfMesher.Vertex c = meshVertices.get(i + 2);

            emitSdfVertex(
                    vertices, pose, a,
                    pulse, bend, normalOffset,
                    alpha, red, green, blue, age
            );

            emitSdfVertex(
                    vertices, pose, b,
                    pulse, bend, normalOffset,
                    alpha, red, green, blue, age
            );

            emitSdfVertex(
                    vertices, pose, c,
                    pulse, bend, normalOffset,
                    alpha, red, green, blue, age
            );

            // Последняя вершина повторяется, поскольку RenderType
            // использует формат QUADS.
            emitSdfVertex(
                    vertices, pose, c,
                    pulse, bend, normalOffset,
                    alpha, red, green, blue, age
            );
        }
    }


    private static void emitSdfVertex(
            VertexConsumer vertices,
            PoseStack.Pose pose,
            RiftSdfMesher.Vertex vertex,
            float pulse,
            float bend,
            float normalOffset,
            int alpha,
            int red,
            int green,
            int blue,
            float age
    ) {
        Vec3 normal = vertex.normal();

        Vec3 position = surfacePosition(vertex.position(), pulse, bend);
        if (normalOffset != 0.0F) {
            position = position.add(normal.scale(normalOffset * pulse));
        }

        float u = wrapTextureCoordinate(
                vertex.u() + age * 0.00035F
        );

        float v = wrapTextureCoordinate(
                vertex.v() + age * 0.00020F
        );

        emitTexturedVertex(
                vertices,
                pose,
                position,
                normal,
                u,
                v,
                red,
                green,
                blue,
                alpha
        );
    }


    private static float wrapTextureCoordinate(float value) {
        return value - (float) Math.floor(value);
    }

}

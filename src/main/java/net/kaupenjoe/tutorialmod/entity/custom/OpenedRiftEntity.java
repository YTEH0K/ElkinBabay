package net.kaupenjoe.tutorialmod.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.kaupenjoe.tutorialmod.rift.ReturnRifts;
import net.kaupenjoe.tutorialmod.rift.RiftManager;
import net.minecraft.world.phys.Vec3;

public class OpenedRiftEntity extends FixedRiftEntity {

    public static final int LIFETIME_TICKS = 20 * 60 * 10;
    public static final int LENGTH = 11;
    public static final int HEIGHT = 4;
    public static final double HALF_LENGTH = LENGTH * 0.5D;
    public static final double HALF_HEIGHT = HEIGHT * 0.5D;
    public static final double HALF_DEPTH = 0.82D;

    private boolean returnOpened;

    public OpenedRiftEntity(
            EntityType<? extends RiftEntity> entityType,
            Level level
    ) {
        super(entityType, level);
    }

    public void startLifetime(long gameTime) {
        startLifetime(gameTime, LIFETIME_TICKS);
    }

    // Общее сечение для визуальной модели, телепортации и маркеров кораблей.
    public static double eyeProfile(double x) {
        if (Math.abs(x) >= HALF_LENGTH) {
            return 0.0D;
        }
        double c = Math.cos(x * Math.PI / (2.0D * HALF_LENGTH));
        return c * (0.35D + 0.65D * c);
    }

    static AABB eyeBounds(Vec3 center, Direction.Axis normal) {
        return normal == Direction.Axis.X
                ? AABB.ofSize(center, 2 * HALF_DEPTH, HEIGHT, LENGTH)
                : AABB.ofSize(center, LENGTH, HEIGHT, 2 * HALF_DEPTH);
    }

    static boolean intersectsEye(Vec3 center, Direction.Axis normal, AABB bounds) {
        // Ближайшая к центру точка AABB лежит в самом широком доступном сечении.
        double dx = Math.max(0, Math.max(bounds.minX - center.x, center.x - bounds.maxX));
        double dy = Math.max(0, Math.max(bounds.minY - center.y, center.y - bounds.maxY));
        double dz = Math.max(0, Math.max(bounds.minZ - center.z, center.z - bounds.maxZ));
        double profile = eyeProfile(normal == Direction.Axis.X ? dz : dx);
        double height = dy / HALF_HEIGHT;
        double depth = (normal == Direction.Axis.X ? dx : dz) / HALF_DEPTH;
        return height * height + depth * depth < profile * profile;
    }

    static Iterable<BlockPos> eyeBlocks(AABB area, Direction.Axis normal) {
        Vec3 center = area.getCenter();
        return () -> BlockPos.betweenClosedStream(area.deflate(1.0E-6))
                .filter(pos -> intersectsEye(center, normal, new AABB(pos)))
                .iterator();
    }

    @Override
    protected AABB makeBoundingBox() {
        return eyeBounds(position().add(0, HALF_HEIGHT, 0), Direction.Axis.Z);
    }

    @Override
    public boolean intersectsPortal(AABB bounds) {
        return intersectsEye(getBoundingBox().getCenter(), Direction.Axis.Z, bounds);
    }

    @Override
    public Iterable<BlockPos> getPortalMarkerPositions() {
        return eyeBlocks(getBoundingBox(), Direction.Axis.Z);
    }

    @Override
    public void onPortalEntry() {
        openReturnPortal(2);
    }

    public void openReturnPortal(int clearance) {
        if (!returnOpened && level() instanceof ServerLevel prison
                && prison.dimension().equals(RiftManager.PRISON_DIMENSION)
                && Level.OVERWORLD.equals(getDestinationDimension()) && getDestinationPos() != null) {
            // The opening starts six blocks above the structure anchor.
            returnOpened = ReturnRifts.openArrival(prison, getDestinationPos(), blockPosition().below(5), clearance);
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        returnOpened = tag.getBoolean("ReturnOpened");
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("ReturnOpened", returnOpened);
    }
}

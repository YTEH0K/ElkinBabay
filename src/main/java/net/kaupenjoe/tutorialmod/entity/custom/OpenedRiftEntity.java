package net.kaupenjoe.tutorialmod.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.kaupenjoe.tutorialmod.rift.RiftLifetimeSavedData;

import java.util.ArrayList;
import java.util.List;

public class OpenedRiftEntity extends RiftEntity {

    public static final int LIFETIME_TICKS = 20 * 60 * 10;
    public static final int LENGTH = 11;
    public static final int HEIGHT = 4;
    public static final double HALF_LENGTH = LENGTH * 0.5D;
    public static final double HALF_HEIGHT = HEIGHT * 0.5D;
    public static final double HALF_DEPTH = 0.82D;

    private long expiresAt = -1;

    public OpenedRiftEntity(
            EntityType<? extends RiftEntity> entityType,
            Level level
    ) {
        super(entityType, level);
    }

    public void startLifetime(long gameTime) {
        this.expiresAt = gameTime + LIFETIME_TICKS;
    }

    public long getExpiresAt() {
        return expiresAt;
    }

    public boolean isPortalOpen() {
        return this.isAlive()
                && this.level() instanceof ServerLevel level
                && level.getGameTime() < expiresAt;
    }

    // Общее сечение для визуальной модели, телепортации и маркеров кораблей.
    public static double eyeProfile(double x) {
        if (Math.abs(x) >= HALF_LENGTH) {
            return 0.0D;
        }
        double c = Math.cos(x * Math.PI / (2.0D * HALF_LENGTH));
        return c * (0.35D + 0.65D * c);
    }

    @Override
    protected AABB makeBoundingBox() {
        return new AABB(
                getX() - HALF_LENGTH,
                getY(),
                getZ() - HALF_DEPTH,
                getX() + HALF_LENGTH,
                getY() + HEIGHT,
                getZ() + HALF_DEPTH
        );
    }

    @Override
    public boolean intersectsPortal(AABB bounds) {
        // Ближайшая к центру точка AABB лежит в самом широком доступном сечении.
        double dx = Math.max(0.0D, Math.max(bounds.minX - getX(), getX() - bounds.maxX));
        double profile = eyeProfile(dx);
        if (profile == 0.0D) {
            return false;
        }

        double centerY = getY() + getBbHeight() * 0.5D;
        double dy = Math.max(0.0D, Math.max(bounds.minY - centerY, centerY - bounds.maxY));
        double dz = Math.max(0.0D, Math.max(bounds.minZ - getZ(), getZ() - bounds.maxZ));
        double y = dy / HALF_HEIGHT;
        double z = dz / HALF_DEPTH;
        return y * y + z * z < profile * profile;
    }

    @Override
    public Iterable<BlockPos> getPortalMarkerPositions() {
        BlockPos base = this.blockPosition();
        List<BlockPos> positions = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(
                base.offset(-LENGTH / 2, 0, -1),
                base.offset(LENGTH / 2, HEIGHT - 1, 1)
        )) {
            if (intersectsPortal(new AABB(pos))) {
                positions.add(pos.immutable());
            }
        }
        return positions;
    }

    @Override
    public void onPortalEntry() {
    }

    @Override
    public void tick() {
        if (this.level() instanceof ServerLevel level) {
            if (!isPortalOpen()) {
                this.discard();
                return;
            }

            RiftLifetimeSavedData.get(level).registerFixed(
                    this.getUUID(),
                    this.blockPosition(),
                    level.getGameTime(),
                    expiresAt
            );
        }

        super.tick();
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);

        expiresAt = tag.contains("ExpiresAt")
                ? tag.getLong("ExpiresAt")
                : -1;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);

        tag.putLong("ExpiresAt", expiresAt);
    }
}
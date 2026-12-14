package net.kaupenjoe.tutorialmod.entity.custom;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.kaupenjoe.tutorialmod.rift.RiftLifetimeSavedData;

public class OpenedRiftEntity extends RiftEntity {

    public static final int LIFETIME_TICKS = 20 * 60;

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

    @Override
    protected AABB makeBoundingBox() {
        return new AABB(
                getX() - 5.5D,
                getY(),
                getZ() - 1.0D,
                getX() + 5.5D,
                getY() + 2.0D,
                getZ() + 1.0D
        );
    }

    @Override
    public Iterable<BlockPos> getPortalMarkerPositions() {
        BlockPos base = this.blockPosition();

        return BlockPos.betweenClosed(
                base.offset(-5, 0, -1),
                base.offset(5, 1, 1)
        );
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
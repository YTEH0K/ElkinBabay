package net.kaupenjoe.tutorialmod.entity.custom;

import net.kaupenjoe.tutorialmod.rift.RiftLifetimeSavedData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/** Portals with an absolute expiry tick, independent of nearby players and chunk loading. */
public abstract class FixedRiftEntity extends RiftEntity {
    private long expiresAt = -1;

    protected FixedRiftEntity(EntityType<? extends RiftEntity> entityType, Level level) {
        super(entityType, level);
    }

    protected final void startLifetime(long gameTime, int duration) {
        expiresAt = gameTime + duration;
    }

    public final long getExpiresAt() {
        return expiresAt;
    }

    public final boolean isPortalOpen() {
        return isAlive() && level() instanceof ServerLevel level && level.getGameTime() < expiresAt;
    }

    @Override
    public void onPortalEntry() {
        // A crossing must not restart a fixed lifetime.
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
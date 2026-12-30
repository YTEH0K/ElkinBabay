package net.kaupenjoe.tutorialmod.entity.custom;

import net.kaupenjoe.tutorialmod.rift.ReturnRifts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ReturnRiftEntity extends FixedRiftEntity {
    public static final int SIZE = 3;
    public static final double RADIUS = SIZE / 2.0;
    private static final EntityDimensions POCKET_DIMENSIONS = EntityDimensions.fixed(SIZE, SIZE);
    private static final EntityDataAccessor<Direction> NORMAL =
            SynchedEntityData.defineId(ReturnRiftEntity.class, EntityDataSerializers.DIRECTION);
    private static final EntityDataAccessor<Boolean> POCKET =
            SynchedEntityData.defineId(ReturnRiftEntity.class, EntityDataSerializers.BOOLEAN);
    private long nextDestinationCheck;
    private boolean restoreEyeMarkers;

    public ReturnRiftEntity(EntityType<? extends ReturnRiftEntity> type, Level level) {
        super(type, level);
    }

    public void place(Vec3 center, Direction normal, boolean pocket) {
        entityData.set(POCKET, pocket);
        entityData.set(NORMAL, normal);
        setPos(center.x, center.y - getBbHeight() * 0.5D, center.z);
        startLifetime(level().getGameTime(), pocket ? ReturnRifts.POCKET_TICKS : ReturnRifts.ARRIVAL_TICKS);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(NORMAL, Direction.SOUTH);
        builder.define(POCKET, false);
    }

    public boolean isPocket() {
        return entityData != null && entityData.get(POCKET);
    }

    public Direction.Axis axis() {
        return entityData == null ? Direction.Axis.Z : entityData.get(NORMAL).getAxis();
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (POCKET.equals(key)) {
            refreshDimensions();
        } else if (NORMAL.equals(key)) {
            setBoundingBox(makeBoundingBox());
        }
    }

    @Override
    public EntityDimensions getDimensions(Pose pose) {
        return isPocket() ? POCKET_DIMENSIONS : super.getDimensions(pose);
    }

    public static AABB bounds(Vec3 center, Direction.Axis axis, boolean pocket) {
        if (pocket) {
            return AABB.ofSize(center, SIZE, SIZE, SIZE);
        }
        return OpenedRiftEntity.eyeBounds(center, axis);
    }

    @Override
    protected AABB makeBoundingBox() {
        return bounds(position().add(0, getBbHeight() * 0.5D, 0), axis(), isPocket());
    }

    // A scroll cast towards a wall three blocks away can graze the caster's arms.
    // Use the body center for players, but allow a ship to enter with its bow.
    @Override
    protected boolean intersectsPortal(Entity entity) {
        if (isPocket() && entity instanceof Player) {
            return containsPlayer(getBoundingBox().getCenter(), entity.getBoundingBox().getCenter());
        }
        return super.intersectsPortal(entity);
    }

    public static boolean containsPlayer(Vec3 center, Vec3 bodyCenter) {
        return center.distanceToSqr(bodyCenter) < RADIUS * RADIUS;
    }

    @Override
    public boolean intersectsPortal(AABB box) {
        Vec3 center = getBoundingBox().getCenter();
        if (isPocket()) {
            return box.distanceToSqr(center) < RADIUS * RADIUS;
        }
        return OpenedRiftEntity.intersectsEye(center, axis(), box);
    }

    public static Iterable<BlockPos> blocks(AABB box, Direction.Axis normal, boolean pocket) {
        if (!pocket) {
            return OpenedRiftEntity.eyeBlocks(box, normal);
        }
        Vec3 center = box.getCenter();
        return () -> BlockPos.betweenClosedStream(box.deflate(1.0E-6))
                .filter(pos -> new AABB(pos).distanceToSqr(center) < RADIUS * RADIUS)
                .iterator();
    }

    @Override
    public Iterable<BlockPos> getPortalMarkerPositions() {
        return blocks(getBoundingBox(), axis(), isPocket());
    }

    @Override
    public void tick() {
        // Saved 3-wide arrival portals have no ship markers at the new edges.
        if (restoreEyeMarkers && level() instanceof ServerLevel serverLevel) {
            restoreEyeMarkers = false;
            if (isPortalOpen()) {
                ensurePortalMarkers(serverLevel);
            }
        }
        super.tick();
    }

    @Override
    public BlockPos resolveDestination(ServerLevel target) {
        if (!isPortalOpen() || level().getGameTime() < nextDestinationCheck) {
            return null;
        }
        // A two-hour portal may outlive the floor or have its exit walled up.
        BlockPos safe = ReturnRifts.safeExit(target, getDestinationPos());
        if (safe == null) {
            nextDestinationCheck = level().getGameTime() + 100;
        } else if (!safe.equals(getDestinationPos())) {
            setDestination(target.dimension(), safe);
        }
        return safe;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(NORMAL, Direction.from3DDataValue(tag.getByte("Normal")));
        entityData.set(POCKET, tag.getBoolean("Pocket"));
        restoreEyeMarkers = !isPocket() && tag.getInt("EyeLength") != OpenedRiftEntity.LENGTH;
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Pocket", isPocket());
        if (!isPocket() && !restoreEyeMarkers) {
            tag.putInt("EyeLength", OpenedRiftEntity.LENGTH);
        }
        tag.putByte("Normal", (byte) entityData.get(NORMAL).get3DDataValue());
    }
}

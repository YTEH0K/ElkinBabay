package net.kaupenjoe.tutorialmod.rift;

import net.kaupenjoe.tutorialmod.compat.aeroportals.AeroPortalsRiftIntegration;
import net.kaupenjoe.tutorialmod.entity.ModEntities;
import net.kaupenjoe.tutorialmod.entity.custom.OpenedRiftEntity;
import net.kaupenjoe.tutorialmod.entity.custom.ReturnRiftEntity;
import net.kaupenjoe.tutorialmod.entity.custom.RiftEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

public final class ReturnRifts {
    public static final int ARRIVAL_TICKS = 20 * 60 * 120;
    public static final int POCKET_TICKS = 20 * 60 * 10;
    private static final double REACH = 5.0;
    private static final double STEP = 0.125;
    private static final int[] HEIGHT_OFFSETS = {0, 1, -1, 2};
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};

    private ReturnRifts() {}

    public enum Result { OPENED, NO_SPACE, NO_DESTINATION }

    private record Placement(Vec3 center, Direction normal, boolean pocket) {
        AABB bounds() {
            return ReturnRiftEntity.bounds(center, normal.getAxis(), pocket);
        }
    }

    private static boolean clear(ServerLevel level, Placement placement) {
        AABB area = placement.bounds();
        if (!level.getWorldBorder().isWithinBounds(area)) {
            return false;
        }
        for (BlockPos block : ReturnRiftEntity.blocks(area, placement.normal().getAxis(), placement.pocket())) {
            if (level.isOutsideBuildHeight(block) || !level.hasChunkAt(block)
                    || !level.getWorldBorder().isWithinBounds(block) || !level.getBlockState(block).isAir()) {
                return false;
            }
        }
        return level.getEntitiesOfClass(RiftEntity.class, area.inflate(0.05)).isEmpty();
    }

    public static boolean canOpenPocket(ResourceKey<Level> dimension) {
        return dimension.equals(Level.OVERWORLD) || dimension.equals(Level.NETHER) || dimension.equals(Level.END);
    }

    public static Result openPocket(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!canOpenPocket(level.dimension())) {
            return Result.NO_DESTINATION;
        }
        Vec3 feet = ModList.get().isLoaded("aeroportals")
                ? AeroPortalsRiftIntegration.getEntityWorldPosition(player) : player.position();
        Vec3 eye = feet.add(0, player.getEyeHeight(), 0);
        Vec3 look = player.getLookAngle().normalize();
        Vec3 end = eye.add(look.scale(REACH));
        Direction normal = Direction.getNearest(look.x, look.y, look.z);
        Vec3 hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player)).getLocation();
        Vec3 bodyCenter = player.getBoundingBox().getCenter().add(feet.subtract(player.position()));

        // Start on the near side of the first obstacle. Check the whole opening, not just its center.
        for (double distance = Math.min(REACH, hit.distanceTo(eye)); distance >= ReturnRiftEntity.RADIUS; distance -= STEP) {
            Vec3 center = eye.add(look.scale(distance));
            Placement place = fit(level, center, normal, bodyCenter, eye);
            if (place == null) {
                continue;
            }

            BlockPos exit = RiftManager.findDestination(level, false);
            if (exit == null) {
                return Result.NO_DESTINATION;
            }
            return spawn(level, place, exit) ? Result.OPENED : Result.NO_SPACE;
        }
        return Result.NO_SPACE;
    }

    private static Placement fit(ServerLevel level, Vec3 point, Direction normal, Vec3 bodyCenter, Vec3 eye) {
        Placement aimed = new Placement(point, normal, true);
        if (!ReturnRiftEntity.containsPlayer(point, bodyCenter) && clear(level, aimed)) {
            return aimed;
        }
        if (normal.getAxis() == Direction.Axis.Y) {
            return null;
        }

        // A slightly lowered gaze should still work on flat ground or in a 3-high passage.
        // Keep the aim point inside the opening and only adjust the height, never cross the wall.
        double base = point.y - ReturnRiftEntity.RADIUS;
        for (int i = 0; i < 2; i++) {
            double y = (i == 0 ? Math.ceil(base) : Math.floor(base)) + ReturnRiftEntity.RADIUS;
            Vec3 aligned = new Vec3(point.x, y, point.z);
            if (y == point.y || aligned.distanceToSqr(eye) > REACH * REACH) {
                continue;
            }
            Placement alternative = new Placement(aligned, normal, true);
            if (!ReturnRiftEntity.containsPlayer(aligned, bodyCenter) && clear(level, alternative)) {
                return alternative;
            }
        }
        return null;
    }

    // Only spend the amulet on a destination that also has room for a return gate.
    static BlockPos findArrival(ServerLevel prison) {
        ServerLevel world = prison.getServer().getLevel(Level.OVERWORLD);
        if (world == null) {
            return null;
        }
        for (int attempt = 0; attempt < 4; attempt++) {
            BlockPos arrival = RiftManager.findDestination(prison, true);
            if (arrival == null) {
                break;
            }
            if (beside(world, arrival, 2) != null) {
                return arrival;
            }
        }
        return null;
    }

    private static Placement beside(ServerLevel level, BlockPos arrival, int clearance) {
        for (int dy : HEIGHT_OFFSETS) {
            for (int distance = clearance; distance <= clearance + 3; distance++) {
                for (Direction side : SIDES) {
                    BlockPos base = arrival.relative(side, distance).above(dy);
                    Vec3 center = Vec3.atBottomCenterOf(base).add(0, OpenedRiftEntity.HALF_HEIGHT, 0);
                    Placement place = new Placement(center, side, false);
                    if (clear(level, place)) {
                        return place;
                    }

                    // Near a chunk edge, try sliding the full eye sideways into the
                    // arrival chunk before searching for another destination.
                    boolean alongX = side.getAxis() == Direction.Axis.Z;
                    int local = (alongX ? base.getX() : base.getZ()) & 15;
                    int half = OpenedRiftEntity.LENGTH / 2;
                    int shift = Math.clamp(local, half, 15 - half) - local;
                    if (shift != 0) {
                        Vec3 shifted = center.add(alongX ? shift : 0, 0, alongX ? 0 : shift);
                        Placement alternative = new Placement(shifted, side, false);
                        if (clear(level, alternative)) {
                            return alternative;
                        }
                    }
                }
            }
        }
        return null;
    }

    public static boolean openArrival(ServerLevel prison, BlockPos arrival, BlockPos exit, int clearance) {
        ServerLevel world = prison.getServer().getLevel(Level.OVERWORLD);
        if (world == null) {
            return false;
        }
        world.getChunkAt(arrival);
        Placement place = beside(world, arrival, clearance);
        if (place == null && clearance > 2) {
            place = beside(world, arrival, 2);
        }
        return place != null && spawn(world, place, exit);
    }

    private static boolean spawn(ServerLevel level, Placement place, BlockPos exit) {
        ReturnRiftEntity portal = ModEntities.RETURN_RIFT.get().create(level);
        if (portal == null) {
            return false;
        }
        portal.place(place.center(), place.normal(), place.pocket());
        portal.setDestination(RiftManager.PRISON_DIMENSION, exit);
        if (!level.addFreshEntity(portal)) {
            return false;
        }
        RiftLifetimeSavedData.get(level).registerFixed(portal.getUUID(), portal.blockPosition(),
                level.getGameTime(), portal.getExpiresAt());
        portal.ensurePortalMarkers(level);
        return true;
    }

    public static BlockPos safeExit(ServerLevel prison, BlockPos preferred) {
        if (!prison.dimension().equals(RiftManager.PRISON_DIMENSION) || preferred == null) {
            return null;
        }
        prison.getChunkAt(preferred);
        for (BlockPos pos : BlockPos.withinManhattan(preferred, 3, 2, 3)) {
            if (prison.hasChunkAt(pos) && RiftManager.isSafeDestination(prison, pos)) {
                return pos.immutable();
            }
        }
        ServerLevel world = prison.getServer().getLevel(Level.OVERWORLD);
        return world == null ? null : RiftManager.findDestination(world, false);
    }
}

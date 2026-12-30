package net.kaupenjoe.tutorialmod.compat.sable;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.mixinterface.player_freezing.PlayerFreezeExtension;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.tracking_points.SubLevelTrackingPointSavedData;
import net.kaupenjoe.tutorialmod.rift.VisAnchorRespawn.Target;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

import java.util.UUID;

// Only called when Sable is installed. Tracking points follow the ship without keeping its chunks loaded.
public final class SableVisAnchor {
    private SableVisAnchor() {}

    @Nullable
    public static UUID bind(ServerLevel level, BlockPos pos, @Nullable UUID previous) {
        var points = SubLevelTrackingPointSavedData.getOrLoad(level);
        if (previous != null) points.removeTrackingPoint(previous);
        if (Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel ship) {
            return points.generateTrackingPoint(pos.getCenter(), ship);
        }
        return null;
    }

    @Nullable
    public static Target resolve(ServerLevel level, UUID pointId) {
        var point = SubLevelTrackingPointSavedData.getOrLoad(level).getTrackingPoint(pointId);
        if (point == null) return null;
        BlockPos pos = BlockPos.containing(point.point().x(), point.point().y(), point.point().z());
        if (!point.inSubLevel()) return new Target(pos, null); // Disassembled onto the ground.

        var container = SubLevelContainer.getContainer(level);
        UUID id = point.subLevelID();
        if (container == null || id == null) return null;
        if (container.getSubLevel(id) == null && point.lastSavedSubLevelPointer() != null) {
            container.getHoldingChunkMap().snatchAndLoad(point.lastSavedSubLevelPointer(), id);
        }

        // Plot coordinates can be reused by an entirely different ship.
        var ship = container.getSubLevel(id);
        if (ship == null || ship.isRemoved() || Sable.HELPER.getContaining(level, pos) != ship) return null;
        return new Target(pos, id);
    }

    public static Vec3 toWorld(ServerLevel level, Vec3 local) {
        return Sable.HELPER.projectOutOfSubLevel(level, local).add(0, 0.15, 0);
    }

    public static void attach(ServerPlayer player, UUID shipId, Vec3 local) {
        if (player instanceof PlayerFreezeExtension tracking) {
            tracking.sable$freezeTo(shipId, new Vector3d(local.x, local.y + 0.15, local.z));
        }
    }
}

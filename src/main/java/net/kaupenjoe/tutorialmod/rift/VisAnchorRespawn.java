package net.kaupenjoe.tutorialmod.rift;

import net.kaupenjoe.tutorialmod.block.ModBlocks;
import net.kaupenjoe.tutorialmod.compat.sable.SableVisAnchor;
import net.kaupenjoe.tutorialmod.distortion.ModAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.portal.DimensionTransition;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static net.minecraft.world.level.block.RespawnAnchorBlock.CHARGE;

public final class VisAnchorRespawn {
    private static final String KEY = "tutorialmod:vis_anchor";
    private static final String POINT = "ShipPoint";
    private static final String POS = "Pos";

    // The position and respawn events run synchronously, with two different player instances.
    private record Spawn(Target target, Vec3 local, Vec3 world) {}
    private final Map<UUID, Spawn> pending = new HashMap<>();

    // Keep this separate from vanilla beds and Nether anchors. NeoForge copies PlayerPersisted on death.
    public static void bind(ServerPlayer player, BlockPos pos) {
        CompoundTag data = player.getPersistentData();
        CompoundTag persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag anchor = new CompoundTag();
        if (ModList.get().isLoaded("sable")) {
            CompoundTag previous = persisted.getCompound(KEY);
            UUID point = SableVisAnchor.bind(player.serverLevel(), pos,
                    previous.hasUUID(POINT) ? previous.getUUID(POINT) : null);
            if (point != null) anchor.putUUID(POINT, point);
        }
        if (!anchor.hasUUID(POINT)) anchor.putLong(POS, pos.asLong());
        persisted.put(KEY, anchor);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
    }

    public record Target(BlockPos pos, @Nullable UUID shipId) {}

    @Nullable
    private static Target resolve(ServerLevel level, CompoundTag anchor) {
        if (anchor.hasUUID(POINT) && ModList.get().isLoaded("sable")) {
            return SableVisAnchor.resolve(level, anchor.getUUID(POINT));
        }
        return anchor.contains(POS, Tag.TAG_LONG) ? new Target(BlockPos.of(anchor.getLong(POS)), null) : null;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void selectPosition(PlayerRespawnPositionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        pending.remove(player.getUUID());

        // At PlayerRespawnEvent the connection still points to the dead player. Choose the
        // destination now, before PlayerList creates and positions the replacement player.
        Spawn spawn = event.isFromEndFight() ? null : findSpawn(player);
        if (spawn == null) {
            RiftManager.selectPrisonRespawn(event, player);
            return;
        }
        event.setDimensionTransition(new DimensionTransition(player.serverLevel(), spawn.world(), Vec3.ZERO,
                player.getYRot(), 0, event.getDimensionTransition().postDimensionTransition()));
        pending.put(player.getUUID(), spawn);
    }

    @Nullable
    private static Spawn findSpawn(ServerPlayer player) {
        ServerLevel level = player.serverLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) return null;
        var distortion = player.getData(ModAttachments.DISTORTION.get());
        if (distortion.isDistortionDeathPending() || distortion.isAtLimit()) return null;

        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        Target target = resolve(level, persisted.getCompound(KEY));
        if (target == null) return null;

        BlockPos pos = target.pos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(ModBlocks.VIS_ANCHOR.get()) || state.getValue(CHARGE) == 0) return null;

        // Test the deck in local block coordinates, then check the actual world space as well.
        for (int dy : new int[]{0, -1, 1}) {
            for (BlockPos candidate : BlockPos.withinManhattan(pos.offset(0, dy, 0), 1, 0, 1)) {
                Vec3 local = DismountHelper.findSafeDismountLocation(EntityType.PLAYER, level, candidate, true);
                if (local == null) continue;
                Vec3 world = target.shipId() == null ? local : SableVisAnchor.toWorld(level, local);
                AABB body = EntityType.PLAYER.getDimensions().makeBoundingBox(world);
                if (!level.getWorldBorder().isWithinBounds(body) || body.minY < level.getMinBuildHeight()
                        || body.maxY > level.getMaxBuildHeight() || !level.noCollision(player, body)
                        || level.containsAnyLiquid(body)) continue;

                return new Spawn(target, local, world);
            }
        }
        return null;
    }

    @SubscribeEvent
    public void finishRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Spawn spawn = pending.remove(player.getUUID());
        ServerLevel level = player.serverLevel();
        if (spawn == null || !level.dimension().equals(Level.OVERWORLD)
                || player.position().distanceToSqr(spawn.world()) > 0.01) return;

        Target target = spawn.target();
        BlockPos pos = target.pos();
        BlockState state = level.getBlockState(pos);
        if (!state.is(ModBlocks.VIS_ANCHOR.get()) || state.getValue(CHARGE) == 0) return;

        if (target.shipId() != null) SableVisAnchor.attach(player, target.shipId(), spawn.local());
        BlockState used = state.setValue(CHARGE, state.getValue(CHARGE) - 1);
        level.setBlock(pos, used, Block.UPDATE_ALL);
        level.gameEvent(GameEvent.BLOCK_CHANGE, pos, GameEvent.Context.of(player, used));
        level.playSound(null, player.blockPosition(), SoundEvents.RESPAWN_ANCHOR_DEPLETE.value(), SoundSource.BLOCKS, 1, 1);
    }
}

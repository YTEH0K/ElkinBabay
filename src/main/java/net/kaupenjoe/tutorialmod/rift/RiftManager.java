package net.kaupenjoe.tutorialmod.rift;

import com.mojang.logging.LogUtils;
import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.entity.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.slf4j.Logger;
import net.kaupenjoe.tutorialmod.entity.custom.AggressiveRiftEntity;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.kaupenjoe.tutorialmod.distortion.DistortionManager;
import net.kaupenjoe.tutorialmod.rift.RiftProtection;
import net.neoforged.fml.ModList;
import net.kaupenjoe.tutorialmod.compat.aeroportals.AeroPortalsRiftIntegration;
import net.kaupenjoe.tutorialmod.rift.RiftLifetimeSavedData;
import net.kaupenjoe.tutorialmod.entity.custom.OpenedRiftEntity;

import java.util.HashSet;
import java.util.UUID;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class RiftManager {
    private static final Logger LOGGER = LogUtils.getLogger();



    public static final ResourceKey<Level> PRISON_DIMENSION = ResourceKey.create(
            Registries.DIMENSION,
            ResourceLocation.fromNamespaceAndPath(TutorialMod.MOD_ID, "prison")
    );

    private static final long AGGRESSIVE_RIFT_INTERVAL_TICKS =
            20L * 60L * 30L;

    private static final double AGGRESSIVE_RIFT_MIN_SPAWN_DISTANCE = 40.0D;
    private static final double AGGRESSIVE_RIFT_MAX_SPAWN_DISTANCE = 60.0D;

    private static final double AGGRESSIVE_RIFT_TELEPORT_RADIUS = 100.0D;

    private static final Map<UUID, AggressiveRiftState> aggressiveRiftStates =
            new HashMap<>();

    private static final class AggressiveRiftState {
        private long nextSpawnTick;
        private UUID activeRiftId;

        private AggressiveRiftState(long nextSpawnTick) {
            this.nextSpawnTick = nextSpawnTick;
        }
    }

    @SubscribeEvent
    public void onLevelTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        ResourceKey<Level> dimension = level.dimension();
        if (dimension.equals(PRISON_DIMENSION) || ReturnRifts.canOpenPocket(dimension)) {
            // Отслеживаем срок жизни открытых и сохранённых разломов даже без игроков.
            RiftLifetimeSavedData.get(level).tick(level);
        }
    }

    private boolean hasNearbyAggressiveRift(
            ServerLevel level,
            ServerPlayer player
    ) {
        AABB bounds = new AABB(
                player.getX() - AggressiveRiftEntity.EFFECT_RADIUS,
                player.getY() - AggressiveRiftEntity.EFFECT_RADIUS,
                player.getZ() - AggressiveRiftEntity.EFFECT_RADIUS,
                player.getX() + AggressiveRiftEntity.EFFECT_RADIUS,
                player.getY() + AggressiveRiftEntity.EFFECT_RADIUS,
                player.getZ() + AggressiveRiftEntity.EFFECT_RADIUS
        );

        double radiusSquared =
                AggressiveRiftEntity.EFFECT_RADIUS
                        * AggressiveRiftEntity.EFFECT_RADIUS;

        return !level.getEntitiesOfClass(
                AggressiveRiftEntity.class,
                bounds,
                rift -> rift.isAlive()
                        && rift.position().distanceToSqr(player.position())
                        <= radiusSquared
        ).isEmpty();
    }

    private static Vec3 findAggressiveRiftSpawnPosition(
            ServerLevel level,
            ServerPlayer player
    ) {
        double minDistanceSquared =
                AGGRESSIVE_RIFT_MIN_SPAWN_DISTANCE
                        * AGGRESSIVE_RIFT_MIN_SPAWN_DISTANCE;

        double maxDistanceSquared =
                AGGRESSIVE_RIFT_MAX_SPAWN_DISTANCE
                        * AGGRESSIVE_RIFT_MAX_SPAWN_DISTANCE;

        for (int attempt = 0; attempt < 128; attempt++) {
            double angle =
                    level.getRandom().nextDouble() * Math.PI * 2.0D;

            double distance =
                    AGGRESSIVE_RIFT_MIN_SPAWN_DISTANCE
                            + level.getRandom().nextDouble()
                            * (
                            AGGRESSIVE_RIFT_MAX_SPAWN_DISTANCE
                                    - AGGRESSIVE_RIFT_MIN_SPAWN_DISTANCE
                    );

            double offsetX = Math.cos(angle) * distance;
            double offsetZ = Math.sin(angle) * distance;

            double offsetY =
                    level.getRandom().nextDouble() * 8.0D - 4.0D;

            double x = player.getX() + offsetX;
            double y = player.getY() + offsetY;
            double z = player.getZ() + offsetZ;

            BlockPos pos = BlockPos.containing(x, y, z);

            if (pos.getY() <= level.getMinBuildHeight() + 1
                    || pos.getY() >= level.getMaxBuildHeight() - 3) {
                continue;
            }

            double actualDx = pos.getX() + 0.5D - player.getX();
            double actualDz = pos.getZ() + 0.5D - player.getZ();

            double actualDistanceSquared =
                    actualDx * actualDx + actualDz * actualDz;

            if (actualDistanceSquared < minDistanceSquared
                    || actualDistanceSquared > maxDistanceSquared) {
                continue;
            }

            if (!level.getBlockState(pos).isAir()
                    || !level.getBlockState(pos.above()).isAir()
                    || !level.getFluidState(pos).isEmpty()) {
                continue;
            }

            return new Vec3(x, y, z);
        }

        return null;
    }

    public static void finishAggressiveRift(ServerLevel level, AggressiveRiftEntity rift) {
        for (ServerPlayer player : getPlayersInRange(
                level, rift.position(), AggressiveRiftEntity.EFFECT_RADIUS
        )) {
            resetAggressiveRiftTimerForPlayer(level, player, rift.getUUID());
            DistortionManager.addDistortion(player, 100);
        }
    }

//    private static void resetAggressiveRiftTimer(
//            ServerLevel level,
//            ServerPlayer player,
//            UUID resolvingRiftId
//    ) {
//        AggressiveRiftState state = aggressiveRiftStates.computeIfAbsent(
//                player.getUUID(),
//                uuid -> new AggressiveRiftState(
//                        level.getGameTime() + AGGRESSIVE_RIFT_INTERVAL_TICKS
//                )
//        );
//
//        if (state.activeRiftId != null) {
//            // Не удаляем разлом, который сейчас выполняет телепортацию.
//            // Он сам завершит работу после получения результата.
//            if (state.activeRiftId.equals(resolvingRiftId)) {
//                state.activeRiftId = null;
//            } else {
//                discardActiveAggressiveRift(level, state);
//            }
//        }
//
//        state.nextSpawnTick =
//                level.getGameTime() + AGGRESSIVE_RIFT_INTERVAL_TICKS;
//    }

    private static void discardActiveAggressiveRift(
            ServerLevel level,
            AggressiveRiftState state
    ) {
        if (state.activeRiftId == null) {
            return;
        }

        Entity activeRift = level.getEntity(state.activeRiftId);

        if (activeRift instanceof AggressiveRiftEntity) {
            activeRift.discard();
        }

        state.activeRiftId = null;
    }



    public void onAggressiveRiftTick(LevelTickEvent.Post event) {
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        if (!level.dimension().equals(Level.OVERWORLD)) {
            return;
        }

        List<ServerPlayer> players = level.players();
        long gameTime = level.getGameTime();

        Set<UUID> currentPlayerIds = new HashSet<>();

        for (ServerPlayer player : players) {
            currentPlayerIds.add(player.getUUID());
        }

        // Удаляем таймеры игроков, покинувших Верхний мир или отключившихся.
        for (UUID playerId : new ArrayList<>(aggressiveRiftStates.keySet())) {
            if (!currentPlayerIds.contains(playerId)) {
                AggressiveRiftState state = aggressiveRiftStates.remove(playerId);
                discardActiveAggressiveRift(level, state);
            }
        }

        for (ServerPlayer player : players) {
            UUID playerId = player.getUUID();

            AggressiveRiftState state = aggressiveRiftStates.get(playerId);

            // Игрок только вошёл в Верхний мир — запускаем его личный таймер.
            if (state == null) {
                aggressiveRiftStates.put(
                        playerId,
                        new AggressiveRiftState(
                                gameTime + AGGRESSIVE_RIFT_INTERVAL_TICKS
                        )
                );

                continue;
            }

            // Таймер ещё не закончился.
            if (gameTime < state.nextSpawnTick) {
                continue;
            }

            // Проверяем, не существует ли ещё разлома этого игрока.
            if (state.activeRiftId != null) {
                Entity activeRift = level.getEntity(state.activeRiftId);

                if (activeRift instanceof AggressiveRiftEntity
                        && activeRift.isAlive()) {
                    continue;
                }

                state.activeRiftId = null;
            }

            // Если игрок уже находится возле другого разлома,
            // собственный разлом ему не создаём.
            if (hasNearbyAggressiveRift(level, player)) {
                continue;
            }

            Vec3 spawnPosition =
                    findAggressiveRiftSpawnPosition(level, player);

            if (spawnPosition == null) {
                state.nextSpawnTick = gameTime + 20L * 5L;
                continue;
            }

            AggressiveRiftEntity rift =
                    ModEntities.AGGRESSIVE_RIFT.get().create(level);

            if (rift == null) {
                continue;
            }

            rift.setPos(
                    spawnPosition.x,
                    spawnPosition.y,
                    spawnPosition.z
            );

            if (level.addFreshEntity(rift)) {
                state.activeRiftId = rift.getUUID();

                // Защита от повторного появления разлома,
                // если предыдущая попытка телепортации завершилась неудачно.
                state.nextSpawnTick =
                        gameTime + AGGRESSIVE_RIFT_INTERVAL_TICKS;

                LOGGER.info(
                        "Aggressive rift spawned near player {} at {}",
                        player.getName().getString(),
                        spawnPosition
                );
            }
        }
    }

    static BlockPos findDestination(ServerLevel sourceLevel, boolean isPrison) {

        ResourceKey<Level> targetDimension = isPrison ? Level.OVERWORLD : PRISON_DIMENSION;
        ServerLevel targetLevel = sourceLevel.getServer().getLevel(targetDimension);
        if (targetLevel == null) {
            LOGGER.error("Rift target dimension {} is not available.", targetDimension.location());
            return null;
        }

        if (isPrison) {
            BlockPos overworldSpawn = targetLevel.getSharedSpawnPos();
            return findRandomSafePosition(
                    targetLevel,
                    overworldSpawn.getX(),
                    overworldSpawn.getZ(),
                    50000,
                    300
            );
        }

        return findRandomSafePosition(targetLevel, 0, 0, 220, 300);
    }

    public static boolean openRift(
            ServerLevel level,
            BlockPos anchor
    ) {
        if (!level.dimension().equals(PRISON_DIMENSION)) {
            return false;
        }

        // Отсчитываем зазор от верхней грани блока до нижней точки глаза.
        int gapAboveAnchor = 5;
        BlockPos portalPos = anchor.above(1 + gapAboveAnchor);

        RiftLifetimeSavedData lifetimeData =
                RiftLifetimeSavedData.get(level);

        for (BlockPos pos : lifetimeData.getActiveRiftPositions()) {
            if (Math.abs(pos.getX() - portalPos.getX()) < OpenedRiftEntity.LENGTH
                    && Math.abs(pos.getY() - portalPos.getY()) <= 5
                    && Math.abs(pos.getZ() - portalPos.getZ()) <= 2) {
                return false;
            }
        }

        OpenedRiftEntity rift =
                ModEntities.OPENED_RIFT.get().create(level);

        if (rift == null) {
            return false;
        }

        rift.setPos(
                portalPos.getX() + 0.5D,
                portalPos.getY(),
                portalPos.getZ() + 0.5D
        );

        for (BlockPos pos : rift.getPortalMarkerPositions()) {
            if (pos.getY() < level.getMinBuildHeight()
                    || pos.getY() >= level.getMaxBuildHeight()
                    || !level.hasChunkAt(pos)
                    || !level.getWorldBorder().isWithinBounds(pos)
                    || !level.getBlockState(pos).isAir()) {
                return false;
            }
        }

        BlockPos destination = ReturnRifts.findArrival(level);

        if (destination == null) {
            return false;
        }

        rift.setDestination(Level.OVERWORLD, destination);
        rift.startLifetime(level.getGameTime());

        if (!level.addFreshEntity(rift)) {
            return false;
        }

        lifetimeData.registerFixed(
                rift.getUUID(),
                rift.blockPosition(),
                level.getGameTime(),
                rift.getExpiresAt()
        );

        rift.ensurePortalMarkers(level);

        return true;
    }

    private static BlockPos getSurfacePosition(ServerLevel level, int x, int z) {
        BlockPos heightmapPos = level.getHeightmapPos(
                Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                new BlockPos(x, level.getMinBuildHeight(), z)
        );

        if (heightmapPos.getY() <= level.getMinBuildHeight() + 1
                || heightmapPos.getY() >= level.getMaxBuildHeight() - 2) {
            return null;
        }
        return heightmapPos;
    }

    static void selectPrisonRespawn(PlayerRespawnPositionEvent event, ServerPlayer player) {
        DimensionTransition original = event.getDimensionTransition();
        if (original.newLevel().dimension().equals(PRISON_DIMENSION)) return;

        ServerLevel prison = player.serverLevel().getServer().getLevel(PRISON_DIMENSION);
        if (prison == null) {
            LOGGER.error("Prison dimension is not available.");
            return;
        }
        BlockPos destination = findRandomSafePosition(prison, 0, 0, 220, 300);
        if (destination == null) {
            LOGGER.error("Could not find a safe respawn position in prison.");
            return;
        }
        event.setDimensionTransition(new DimensionTransition(prison, Vec3.atBottomCenterOf(destination),
                Vec3.ZERO, player.getYRot(), 0, original.postDimensionTransition()));
    }

    public static boolean teleportPlayer(ServerPlayer player, ServerLevel sourceLevel) {
        ServerLevel targetLevel;
        BlockPos destination;

        if (sourceLevel.dimension().equals(PRISON_DIMENSION)) {
            targetLevel = sourceLevel.getServer().getLevel(Level.OVERWORLD);
            if (targetLevel == null) {
                LOGGER.error("Rift target dimension {} is not available.", Level.OVERWORLD.location());
                return false;
            }

            BlockPos overworldSpawn = targetLevel.getSharedSpawnPos();
            destination = findRandomSafePosition(
                    targetLevel,
                    overworldSpawn.getX(),
                    overworldSpawn.getZ(),
                    10000000,
                    300
            );
        } else if (sourceLevel.dimension().equals(Level.OVERWORLD)) {
            targetLevel = sourceLevel.getServer().getLevel(PRISON_DIMENSION);
            if (targetLevel == null) {
                LOGGER.error("Rift target dimension {} is not available.", PRISON_DIMENSION.location());
                return false;
            }

            destination = findRandomSafePosition(targetLevel, 0, 0, 220, 300);
        } else {
            return false;
        }

        if (destination == null) {
            LOGGER.error(
                    "Could not find a safe destination in dimension {} (search center {}, {}, radius {}).",
                    targetLevel.dimension().location(),
                    targetLevel.dimension().equals(PRISON_DIMENSION) ? 0 : targetLevel.getSharedSpawnPos().getX(),
                    targetLevel.dimension().equals(PRISON_DIMENSION) ? 0 : targetLevel.getSharedSpawnPos().getZ(),
                    targetLevel.dimension().equals(PRISON_DIMENSION) ? 220 : 10000000
            );
            return false;
        }

        boolean teleported = player.teleportTo(
                targetLevel,
                destination.getX() + 0.5,
                destination.getY(),
                destination.getZ() + 0.5,
                Set.of(),
                player.getYRot(),
                player.getXRot()
        );

        if (!teleported) {
            LOGGER.error(
                    "Teleportation to dimension {} at {} was rejected by the server.",
                    targetLevel.dimension().location(),
                    destination
            );
            return false;
        }

        player.setDeltaMovement(Vec3.ZERO);
        return true;
    }

    private static BlockPos findRandomSafePosition(
            ServerLevel level,
            int centerX,
            int centerZ,
            int radius,
            int attempts
    ) {
        int clusters = Math.min(16, Math.max(1, (attempts + 15) / 16));
        int attemptsPerCluster = Math.max(16, (attempts + clusters - 1) / clusters);

        for (int cluster = 0; cluster < clusters; cluster++) {
            int searchCenterX = centerX + level.getRandom().nextInt(radius * 2 + 1) - radius;
            int searchCenterZ = centerZ + level.getRandom().nextInt(radius * 2 + 1) - radius;

            BlockPos found = searchSafeCluster(level, searchCenterX, searchCenterZ, attemptsPerCluster);
            if (found != null) {
                return found;
            }
        }

        BlockPos sharedSpawn = level.getSharedSpawnPos();
        int fallbackCenterX = level.dimension().equals(Level.OVERWORLD)
                ? sharedSpawn.getX()
                : centerX;
        int fallbackCenterZ = level.dimension().equals(Level.OVERWORLD)
                ? sharedSpawn.getZ()
                : centerZ;
        int fallbackRadius = Math.min(radius, level.dimension().equals(Level.OVERWORLD) ? 256 : 128);

        for (int cluster = 0; cluster < 12; cluster++) {
            int searchRadius = Math.min(fallbackRadius, 32 << Math.min(cluster / 3, 3));
            int searchCenterX = fallbackCenterX
                    + level.getRandom().nextInt(searchRadius * 2 + 1) - searchRadius;
            int searchCenterZ = fallbackCenterZ
                    + level.getRandom().nextInt(searchRadius * 2 + 1) - searchRadius;

            BlockPos found = searchSafeCluster(level, searchCenterX, searchCenterZ, 16);
            if (found != null) {
                return found;
            }
        }

        return null;
    }

    private static BlockPos searchSafeCluster(
            ServerLevel level,
            int centerX,
            int centerZ,
            int attempts
    ) {
        for (int attempt = 0; attempt < attempts; attempt++) {
            int x = centerX + level.getRandom().nextInt(33) - 16;
            int z = centerZ + level.getRandom().nextInt(33) - 16;

            BlockPos horizontalPos = new BlockPos(x, level.getMinBuildHeight(), z);
            if (!level.getWorldBorder().isWithinBounds(horizontalPos)) {
                continue;
            }

            level.getChunk(x >> 4, z >> 4);

            BlockPos pos = getSurfacePosition(level, x, z);
            if (pos == null || !isSafeDestination(level, pos)) {
                continue;
            }

            return pos;
        }

        return null;
    }

    static boolean isSafeDestination(ServerLevel level, BlockPos pos) {
        if (pos.getY() <= level.getMinBuildHeight() + 1
                || pos.getY() >= level.getMaxBuildHeight() - 2
                || !level.getWorldBorder().isWithinBounds(pos)) {
            return false;
        }

        BlockState feet = level.getBlockState(pos);
        BlockState head = level.getBlockState(pos.above());
        if (!feet.isAir()
                || !head.isAir()
                || !level.getFluidState(pos).isEmpty()
                || !level.getFluidState(pos.above()).isEmpty()) {
            return false;
        }

        BlockPos floorPos = pos.below();
        BlockState floor = level.getBlockState(floorPos);
        return floor.isFaceSturdy(level, floorPos, Direction.UP)
                && level.getFluidState(floorPos).isEmpty();
    }
    public static void resetAggressiveRiftTimerForPlayer(
            ServerLevel level,
            ServerPlayer player,
            UUID resolvingRiftId
    ) {
        AggressiveRiftState state = aggressiveRiftStates.computeIfAbsent(
                player.getUUID(),
                uuid -> new AggressiveRiftState(
                        level.getGameTime() + AGGRESSIVE_RIFT_INTERVAL_TICKS
                )
        );

        // Убираем ссылку только на тот портал, который сейчас завершается.
        // Другой активный портал этого игрока не трогаем.
        if (resolvingRiftId != null
                && resolvingRiftId.equals(state.activeRiftId)) {
            state.activeRiftId = null;
        }

        state.nextSpawnTick =
                level.getGameTime() + AGGRESSIVE_RIFT_INTERVAL_TICKS;
    }
    public static void resetAggressiveRiftTimersInRadius(
            ServerLevel level,
            Vec3 center,
            double radius,
            UUID resolvingRiftId
    ) {
        for (ServerPlayer player : getPlayersInRange(level, center, radius)) {
            resetAggressiveRiftTimerForPlayer(level, player, resolvingRiftId);
        }
    }

    private static List<ServerPlayer> getPlayersInRange(
            ServerLevel level,
            Vec3 center,
            double radius
    ) {
        List<ServerPlayer> nearbyPlayers = new ArrayList<>();
        double radiusSquared = radius * radius;
        boolean aeroPortalsLoaded = ModList.get().isLoaded("aeroportals");

        for (ServerPlayer player : level.players()) {
            Vec3 playerPosition = aeroPortalsLoaded
                    ? AeroPortalsRiftIntegration.getEntityWorldPosition(player)
                    : player.position();

            if (playerPosition.distanceToSqr(center) <= radiusSquared) {
                nearbyPlayers.add(player);
            }
        }

        return nearbyPlayers;
    }

    public static boolean cancelNearestAggressiveRift(
            ServerPlayer player
    ) {
        ServerLevel level = player.serverLevel();

        if (!level.dimension().equals(Level.OVERWORLD)) {
            return false;
        }

        Vec3 playerPosition = player.position();

        if (ModList.get().isLoaded("aeroportals")) {
            playerPosition =
                    AeroPortalsRiftIntegration.getEntityWorldPosition(player);
        }

        double radius = AggressiveRiftEntity.EFFECT_RADIUS;
        double radiusSquared = radius * radius;

        AABB searchBounds = new AABB(
                playerPosition.x - radius,
                playerPosition.y - radius,
                playerPosition.z - radius,
                playerPosition.x + radius,
                playerPosition.y + radius,
                playerPosition.z + radius
        );

        AggressiveRiftEntity nearestRift = null;
        double nearestDistance = Double.MAX_VALUE;

        for (AggressiveRiftEntity rift : level.getEntitiesOfClass(
                AggressiveRiftEntity.class,
                searchBounds
        )) {
            if (!rift.isAlive()) {
                continue;
            }

            double distance = rift.position()
                    .distanceToSqr(playerPosition);

            if (distance > radiusSquared || distance >= nearestDistance) {
                continue;
            }

            nearestRift = rift;
            nearestDistance = distance;
        }

        if (nearestRift == null) {
            return false;
        }

        // Сначала сбрасываем таймеры всем рядом находящимся игрокам.
        resetAggressiveRiftTimersInRadius(
                level,
                nearestRift.position(),
                radius,
                nearestRift.getUUID()
        );

        LOGGER.info(
                "Aggressive rift {} was cancelled by player {}.",
                nearestRift.getUUID(),
                player.getName().getString()
        );

        // discard() вызовет remove(), который уберёт маркеры AeroPortals.
        nearestRift.discard();

        return true;
    }
}

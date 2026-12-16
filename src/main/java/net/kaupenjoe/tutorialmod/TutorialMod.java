package net.kaupenjoe.tutorialmod;

import com.mojang.logging.LogUtils;
import net.kaupenjoe.tutorialmod.block.ModBlocks;
import net.kaupenjoe.tutorialmod.client.renderer.RiftRenderer;
import net.kaupenjoe.tutorialmod.entity.ModEntities;
import net.kaupenjoe.tutorialmod.item.ModCreativeModeTabs;
import net.kaupenjoe.tutorialmod.compat.thaumaturge.AmberDruseRecipe;
import net.kaupenjoe.tutorialmod.item.ModItems;
import net.kaupenjoe.tutorialmod.rift.RiftManager;
import net.kaupenjoe.tutorialmod.worldgen.ModWorldgen;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import org.slf4j.Logger;
import net.kaupenjoe.tutorialmod.compat.aeroportals.AeroPortalsRiftIntegration;
import net.neoforged.fml.ModList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.kaupenjoe.tutorialmod.client.renderer.AggressiveRiftRenderer;
import net.kaupenjoe.tutorialmod.distortion.DistortionCommands;
import net.kaupenjoe.tutorialmod.distortion.DistortionManager;
import net.kaupenjoe.tutorialmod.distortion.ModAttachments;
import net.kaupenjoe.tutorialmod.distortion.network.DistortionNetwork;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.kaupenjoe.tutorialmod.rift.client.RiftCompassClientState;
import net.minecraft.client.renderer.item.CompassItemPropertyFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.kaupenjoe.tutorialmod.rift.client.RiftCompassClientState;
import net.kaupenjoe.tutorialmod.distortion.DistortionEffectManager;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@Mod(TutorialMod.MOD_ID)
public class TutorialMod {
    public static final String MOD_ID = "tutorialmod";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String FIRST_JOIN_TAG =
            "tutorialmod_first_joined";

    public TutorialMod(IEventBus modEventBus, ModContainer modContainer) {
        modEventBus.addListener(this::commonSetup);
        NeoForge.EVENT_BUS.register(this);
        NeoForge.EVENT_BUS.register(new RiftManager());
        NeoForge.EVENT_BUS.register(new DistortionManager());
        NeoForge.EVENT_BUS.addListener(DistortionCommands::register);
        NeoForge.EVENT_BUS.register(new DistortionEffectManager());

        ModAttachments.register(modEventBus);

        modEventBus.addListener(DistortionNetwork::registerPayloads);

        ModCreativeModeTabs.register(modEventBus);
        ModItems.register(modEventBus);
        AmberDruseRecipe.register(modEventBus);
        ModBlocks.register(modEventBus);
        ModEntities.register(modEventBus);
        ModWorldgen.register(modEventBus);

        modEventBus.addListener(this::addCreative);
        modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
    }

    private void commonSetup(final FMLCommonSetupEvent event) {
        if (ModList.get().isLoaded("aeroportals")) {
            event.enqueueWork(
                    AeroPortalsRiftIntegration::register
            );
        }
    }

    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.INGREDIENTS) {

            event.accept(ModItems.RIFT_SEAL);
            event.accept(ModItems.RIFT_COMPASS);
            event.accept(ModItems.AMBER_DRUSE);
            event.accept(ModItems.VIS_PEARL);
            event.accept(ModItems.PRISMATIC_AMULET);
            event.accept(ModItems.POCKET_RIFT_SCROLL);
        }

        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {

        }
    }

    @SubscribeEvent
    public void onBedUse(PlayerInteractEvent.RightClickBlock event) {
        Level level = event.getLevel();

        if (!level.dimension().equals(Level.OVERWORLD)) {
            return;
        }

        BlockPos clickedPos = event.getPos();
        BlockState state = level.getBlockState(clickedPos);

        if (!(state.getBlock() instanceof BedBlock)) {
            return;
        }

        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.SUCCESS);

        if (level.isClientSide) {
            return;
        }

        BlockPos headPos = state.getValue(BedBlock.PART) == BedPart.HEAD
                ? clickedPos
                : clickedPos.relative(state.getValue(BedBlock.FACING));

        BlockState headState = level.getBlockState(headPos);

        if (!(headState.getBlock() instanceof BedBlock)) {
            return;
        }

        BlockPos footPos = headPos.relative(
                headState.getValue(BedBlock.FACING).getOpposite()
        );

        level.removeBlock(headPos, false);
        level.removeBlock(footPos, false);

        Vec3 explosionPos = headPos.getCenter();

        level.explode(
                null,
                level.damageSources().badRespawnPointExplosion(explosionPos),
                null,
                explosionPos,
                5.0F,
                true,
                Level.ExplosionInteraction.BLOCK
        );
    }

    @SubscribeEvent
    public void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        RiftManager.teleportToPrison(player);
    }

    @SubscribeEvent
    public void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }

        if (player.getPersistentData().getBoolean(FIRST_JOIN_TAG)) {
            return;
        }

        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }

        if (level.dimension().equals(RiftManager.PRISON_DIMENSION)) {
            player.getPersistentData().putBoolean(FIRST_JOIN_TAG, true);
            return;
        }

        if (!level.dimension().equals(Level.OVERWORLD)) {
            return;
        }

        if (RiftManager.teleportPlayer(player, level)) {
            player.getPersistentData().putBoolean(FIRST_JOIN_TAG, true);

            LOGGER.info(
                    "Player {} was sent to the prison for the first time.",
                    player.getName().getString()
            );
        }
    }

    @SubscribeEvent
    public void onPlayerClone(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().getBoolean(FIRST_JOIN_TAG)) {
            event.getEntity().getPersistentData().putBoolean(
                    FIRST_JOIN_TAG,
                    true
            );
        }
    }

    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
    }

    @EventBusSubscriber(modid = MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
    public static class ClientModEvents {
        @SubscribeEvent
        public static void onClientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                ItemProperties.register(
                        ModItems.RIFT_COMPASS.get(),
                        ResourceLocation.fromNamespaceAndPath(
                                MOD_ID,
                                "angle"
                        ),
                        new CompassItemPropertyFunction((level, stack, entity) -> {
                            if (level == null
                                    || entity == null
                                    || !RiftCompassClientState.hasTarget()) {
                                return null;
                            }

                            // Не используем цель, если она принадлежит другому измерению.
                            if (!level.dimension().location().toString().equals(
                                    RiftCompassClientState.getDimension()
                            )) {
                                return null;
                            }

                            BlockPos target = new BlockPos(
                                    RiftCompassClientState.getX(),
                                    RiftCompassClientState.getY(),
                                    RiftCompassClientState.getZ()
                            );

                            return GlobalPos.of(level.dimension(), target);
                        })
                );
            });
        }

        @SubscribeEvent
        public static void registerEntityRenderers(EntityRenderersEvent.RegisterRenderers event) {
            event.registerEntityRenderer(ModEntities.RIFT.get(), RiftRenderer::new);
            event.registerEntityRenderer(ModEntities.RETURN_RIFT.get(), RiftRenderer::new);
            event.registerEntityRenderer(
                    ModEntities.AGGRESSIVE_RIFT.get(),
                    AggressiveRiftRenderer::new
            );
            event.registerEntityRenderer(
                    ModEntities.OPENED_RIFT.get(),
                    RiftRenderer::new
            );
        }
    }
}

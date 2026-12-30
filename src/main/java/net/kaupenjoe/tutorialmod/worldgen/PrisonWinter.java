package net.kaupenjoe.tutorialmod.worldgen;

import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.compat.aeroportals.AeroPortalsRiftIntegration;
import net.kaupenjoe.tutorialmod.rift.RiftManager;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;

@EventBusSubscriber(modid = TutorialMod.MOD_ID)
public final class PrisonWinter {
    private static final double INNER_RADIUS = 1600.0D;

    private PrisonWinter() {
    }

    // Граница совпадает с генератором поверхности и сохраняется в пещерах.
    static boolean contains(double x, double z) {
        return x * x + z * z > INNER_RADIUS * INNER_RADIUS;
    }

    public static boolean contains(Level level, BlockPos pos) {
        return level.dimension().equals(RiftManager.PRISON_DIMENSION) && inWinterRing(level, pos);
    }

    private static boolean inWinterRing(Level level, BlockPos pos) {
        if (ModList.get().isLoaded("aeroportals")) {
            pos = AeroPortalsRiftIntegration.getWorldBlockPosition(level, pos);
        }
        return contains(pos.getX(), pos.getZ());
    }

    public static boolean preventsGrowth(Level level, BlockPos pos, BlockState state) {
        if (!level.dimension().equals(RiftManager.PRISON_DIMENSION)) {
            return false;
        }
        boolean plant = state.is(BlockTags.CROPS) || state.is(BlockTags.SAPLINGS)
                || state.getBlock() instanceof CropBlock || state.getBlock() instanceof StemBlock
                || state.getBlock() instanceof SaplingBlock || state.is(Blocks.NETHER_WART);
        return plant && inWinterRing(level, pos);
    }

    @SubscribeEvent
    public static void onBonemeal(BonemealEvent event) {
        if (preventsGrowth(event.getLevel(), event.getPos(), event.getState())) {
            event.setSuccessful(false);
        }
    }
}

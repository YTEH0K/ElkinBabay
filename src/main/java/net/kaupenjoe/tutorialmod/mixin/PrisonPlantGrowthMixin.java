package net.kaupenjoe.tutorialmod.mixin;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.kaupenjoe.tutorialmod.worldgen.PrisonWinter;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class PrisonPlantGrowthMixin {
    // CropGrowEvent не вызывается у кувшинницы и на первой стадии роста саженцев.
    @WrapWithCondition(method = "randomTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;randomTick("
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/server/level/ServerLevel;"
                    + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private boolean tutorialmod$allowGrowth(Block block, BlockState state, ServerLevel level,
                                            BlockPos pos, RandomSource random) {
        return !PrisonWinter.preventsGrowth(level, pos, state);
    }
}

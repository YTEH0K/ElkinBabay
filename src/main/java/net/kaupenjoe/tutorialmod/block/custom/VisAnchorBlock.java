package net.kaupenjoe.tutorialmod.block.custom;

import com.mojang.serialization.MapCodec;
import net.kaupenjoe.tutorialmod.item.ModItems;
import net.kaupenjoe.tutorialmod.rift.VisAnchorRespawn;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;

import java.util.List;

import static net.minecraft.world.level.block.RespawnAnchorBlock.CHARGE;
import static net.minecraft.world.level.block.RespawnAnchorBlock.MAX_CHARGES;

public final class VisAnchorBlock extends Block {
    public static final MapCodec<VisAnchorBlock> CODEC = simpleCodec(VisAnchorBlock::new);

    public VisAnchorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CHARGE, 0));
    }

    @Override
    public MapCodec<VisAnchorBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(CHARGE);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!level.dimension().equals(Level.OVERWORLD)) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.tutorialmod.vis_anchor.overworld_only"), true);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        if (stack.is(ModItems.VIS_PEARL.get())) {
            if (player instanceof ServerPlayer serverPlayer) {
                int charges = state.getValue(CHARGE);
                if (charges < MAX_CHARGES) {
                    RespawnAnchorBlock.charge(player, level, pos, state);
                    stack.consume(1, player);
                    charges++;
                }
                // A full anchor still accepts a binding without spending another pearl.
                bind(serverPlayer, pos, charges);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (hand == InteractionHand.MAIN_HAND && player.getOffhandItem().is(ModItems.VIS_PEARL.get())) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer && level.dimension().equals(Level.OVERWORLD)) {
            if (state.getValue(CHARGE) == 0) {
                player.displayClientMessage(Component.translatable("message.tutorialmod.vis_anchor.empty"), true);
            } else {
                bind(serverPlayer, pos, state.getValue(CHARGE));
                level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, SoundSource.BLOCKS, 1, 1);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void bind(ServerPlayer player, BlockPos pos, int charges) {
        VisAnchorRespawn.bind(player, pos);
        player.displayClientMessage(Component.translatable("message.tutorialmod.vis_anchor.bound", charges), true);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return RespawnAnchorBlock.getScaledChargeLevel(state, 15);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tutorialmod.vis_anchor").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.tutorialmod.vis_anchor.use").withStyle(ChatFormatting.GRAY));
    }
}

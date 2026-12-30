package net.kaupenjoe.tutorialmod.item.custom;

import net.kaupenjoe.tutorialmod.block.ModBlocks;
import net.kaupenjoe.tutorialmod.rift.RiftManager;
import net.kaupenjoe.tutorialmod.compat.aeroportals.AeroPortalsRiftIntegration;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

import java.util.List;

public final class PrismaticAmuletItem extends Item {

    private static final int SEARCH_RADIUS = 25;

    public PrismaticAmuletItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tutorialmod.prismatic_amulet").withStyle(ChatFormatting.GOLD));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(
            Level level,
            Player player,
            InteractionHand hand
    ) {
        ItemStack stack = player.getItemInHand(hand);

        if (!level.dimension().equals(RiftManager.PRISON_DIMENSION)) {
            return InteractionResultHolder.pass(stack);
        }

        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }

        if (!(level instanceof ServerLevel serverLevel)
                || !(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResultHolder.fail(stack);
        }

        if (player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }

        player.getCooldowns().addCooldown(this, 20);

        BlockPos anchor = findNearestAnchor(
                serverLevel,
                serverPlayer
        );

        if (anchor == null) {
            return InteractionResultHolder.fail(stack);
        }

        if (!RiftManager.openRift(serverLevel, anchor)) {
            serverPlayer.sendSystemMessage(
                    Component.translatable("message.tutorialmod.rift.open_failed")
            );

            return InteractionResultHolder.fail(stack);
        }

        if (!player.getAbilities().instabuild) {
            stack.shrink(1);
        }

        return InteractionResultHolder.success(stack);
    }

    private BlockPos findNearestAnchor(
            ServerLevel level,
            ServerPlayer player
    ) {
        Vec3 playerPosition = player.position();

        if (ModList.get().isLoaded("aeroportals")) {
            playerPosition =
                    AeroPortalsRiftIntegration.getEntityWorldPosition(player);
        }

        BlockPos center = BlockPos.containing(playerPosition);

        BlockPos nearest = null;

        double nearestDistance =
                SEARCH_RADIUS * SEARCH_RADIUS;

        for (BlockPos pos : BlockPos.betweenClosed(
                center.offset(-SEARCH_RADIUS, -SEARCH_RADIUS, -SEARCH_RADIUS),
                center.offset(SEARCH_RADIUS, SEARCH_RADIUS, SEARCH_RADIUS)
        )) {
            if (pos.getY() < level.getMinBuildHeight()
                    || pos.getY() >= level.getMaxBuildHeight()) {
                continue;
            }

            double distance = pos.getCenter()
                    .distanceToSqr(playerPosition);

            if (distance > nearestDistance) {
                continue;
            }

            if (!level.hasChunkAt(pos)) {
                continue;
            }

            if (!level.getBlockState(pos).is(ModBlocks.BISMUTH_BLOCK.get())) {
                continue;
            }

            nearest = pos.immutable();
            nearestDistance = distance;
        }

        return nearest;
    }
}
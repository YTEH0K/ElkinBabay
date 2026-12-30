package net.kaupenjoe.tutorialmod.item.custom;

import net.kaupenjoe.tutorialmod.rift.ReturnRifts;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public final class PocketRiftScrollItem extends Item {
    public PocketRiftScrollItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tutorialmod.pocket_rift_scroll").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.tutorialmod.pocket_rift_scroll.use").withStyle(ChatFormatting.GRAY));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!ReturnRifts.canOpenPocket(level.dimension())) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.tutorialmod.rift.unsupported_dimension"), true);
            }
            return InteractionResultHolder.fail(stack);
        }
        if (level.isClientSide) {
            return InteractionResultHolder.success(stack);
        }
        if (!(player instanceof ServerPlayer serverPlayer) || player.getCooldowns().isOnCooldown(this)) {
            return InteractionResultHolder.fail(stack);
        }

        ReturnRifts.Result result = ReturnRifts.openPocket(serverPlayer);
        if (result != ReturnRifts.Result.OPENED) {
            String key = result == ReturnRifts.Result.NO_SPACE ? "no_space" : "no_destination";
            player.displayClientMessage(Component.translatable("message.tutorialmod.rift." + key), true);
            player.getCooldowns().addCooldown(this, 10);
            return InteractionResultHolder.fail(stack);
        }

        player.getCooldowns().addCooldown(this, 20);
        stack.consume(1, player);
        return InteractionResultHolder.success(stack);
    }
}

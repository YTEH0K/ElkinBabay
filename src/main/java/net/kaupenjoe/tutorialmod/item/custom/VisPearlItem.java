package net.kaupenjoe.tutorialmod.item.custom;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

public final class VisPearlItem extends Item {
    private static final int BURN_INTERVAL = 20;
    private static final float BURN_DAMAGE = 1.0F;

    public VisPearlItem(Properties properties) {
        super(properties);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (level.isClientSide || !(entity instanceof Player player) || player.tickCount % BURN_INTERVAL != 0
                || player.isCreative() || player.isSpectator()) {
            return;
        }

        // Only one held stack can deal damage, even with a pearl in each hand.
        ItemStack mainHand = player.getMainHandItem();
        if (stack == mainHand || (stack == player.getOffhandItem() && !mainHand.is(this))) {
            // Direct fire damage respects Fire Resistance and leaves no lingering fire.
            player.hurt(player.damageSources().onFire(), BURN_DAMAGE);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.tutorialmod.vis_pearl").withStyle(ChatFormatting.GOLD));
    }
}

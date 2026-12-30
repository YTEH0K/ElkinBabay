package net.kaupenjoe.tutorialmod.client;

import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.compat.thaumaturge.AmberDruseRecipe;
import net.kaupenjoe.tutorialmod.item.ModItems;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

import java.util.List;

@EventBusSubscriber(modid = TutorialMod.MOD_ID, value = Dist.CLIENT)
public final class AmberDruseColors {
    private static final List<Integer> PREVIEW = List.of(
            0x3cd4fc, 0x3cd4fc, 0x56c000, 0xff5a01, 0xff5a01, 0xff5a01, 0xff5a01, 0xffff7e);
    // Distribute the sorted colors across the back row, sides and front of the cluster.
    private static final int[] POSITIONS = {3, 0, 2, 4, 5, 7, 1, 6};

    @SubscribeEvent
    public static void register(RegisterColorHandlersEvent.Item event) {
        event.register(AmberDruseColors::tint, ModItems.AMBER_DRUSE.get());
    }

    private static int tint(ItemStack stack, int layer) {
        // Layer 0 is the amber and outlines. Layers 1–8 and 9–16 share the same crystal order.
        if (layer < 1 || layer > 2 * POSITIONS.length) return -1;
        var colors = stack.getOrDefault(AmberDruseRecipe.COLORS.get(), PREVIEW);
        int color = colors.get(POSITIONS[(layer - 1) % POSITIONS.length]);
        return 0xff000000 | facet(color, layer > POSITIONS.length);
    }

    private static int facet(int color, boolean light) {
        // Older clusters may still store Vitium or other unsupported colors. Display them as Ordo.
        return switch (color) {
            case 0x56c000 -> light ? 0xa4ff41 : 0x4cb52c; // Terra
            case 0x3cd4fc -> light ? 0x20ffff : 0x079fc5; // Aqua
            case 0xff5a01 -> light ? 0xff8844 : 0xe83628; // Ignis
            case 0xffff7e -> light ? 0xfff6a0 : 0xe0a637; // Aer
            case 0x404040 -> light ? 0x484755 : 0x16151e; // Perditio
            default -> light ? 0xfaffff : 0xcad4eb; // Ordo (0xd5d4ec)
        };
    }
}

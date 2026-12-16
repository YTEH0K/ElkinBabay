package net.kaupenjoe.tutorialmod.item;

import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.item.custom.PipeItem;
import net.kaupenjoe.tutorialmod.item.custom.PocketRiftScrollItem;
import net.kaupenjoe.tutorialmod.item.custom.PrismaticAmuletItem;
import net.kaupenjoe.tutorialmod.item.custom.RiftCompassItem;
import net.kaupenjoe.tutorialmod.item.custom.VisPearlItem;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

public class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(TutorialMod.MOD_ID);

    public static final DeferredItem<Item> PIPE = ITEMS.register("pipe",
            () -> new PipeItem(new Item.Properties()));

    public static final DeferredItem<Item> AMBER_DRUSE = ITEMS.registerSimpleItem("amber_druse");

    public static final DeferredItem<VisPearlItem> VIS_PEARL = ITEMS.register("vis_pearl",
            () -> new VisPearlItem(new Item.Properties()));

    public static final DeferredItem<Item> PRISMATIC_AMULET = ITEMS.register("prismatic_amulet",
            () -> new PrismaticAmuletItem(new Item.Properties().stacksTo(1)));

    public static final DeferredItem<Item> POCKET_RIFT_SCROLL = ITEMS.register("pocket_rift_scroll",
            () -> new PocketRiftScrollItem(new Item.Properties().stacksTo(16)));

    // Keep existing seals in saved inventories, without the old activation behavior.
    public static final DeferredItem<Item> RIFT_SEAL =
            ITEMS.registerSimpleItem("rift_seal", new Item.Properties().stacksTo(16));

    public static final DeferredItem<Item> RIFT_COMPASS =
            ITEMS.register(
                    "rift_compass",
                    () -> new RiftCompassItem(
                            new Item.Properties().stacksTo(1)
                    )
            );


    public static void register(IEventBus eventBus) {
        ITEMS.register(eventBus);
    }
}

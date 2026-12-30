package net.kaupenjoe.tutorialmod.compat.jei;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.IVanillaCategoryExtensionRegistration;
import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.compat.thaumaturge.AmberDruseRecipe;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

import java.util.List;

@JeiPlugin
public final class RiftJeiPlugin implements IModPlugin {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TutorialMod.MOD_ID, "jei");

    @Override
    public ResourceLocation getPluginUid() {
        return ID;
    }

    @Override
    public void registerVanillaCategoryExtensions(IVanillaCategoryExtensionRegistration registration) {
        if (ModList.get().isLoaded("thaumaturge")) {
            registration.getCraftingCategory().addExtension(AmberDruseRecipe.class, new AmberDruseExtension());
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        // JEI already indexes the server's crafting and smelting recipes. Add only the
        // explanations here, and respect missing optional ingredients and datapack changes.
        var level = Minecraft.getInstance().level;
        if (level == null) return;

        for (String path : List.of("amber_druse", "vis_pearl_from_smelting", "prismatic_amulet", "pocket_rift_scroll")) {
            var id = ResourceLocation.fromNamespaceAndPath(TutorialMod.MOD_ID, path);
            level.getRecipeManager().byKey(id).ifPresent(holder -> {
                ItemStack output = holder.value().getResultItem(level.registryAccess());
                if (!output.isEmpty()) {
                    String item = path.equals("vis_pearl_from_smelting") ? "vis_pearl" : path;
                    registration.addItemStackInfo(output, Component.translatable("jei.tutorialmod.info." + item));
                }
            });
        }
    }
}

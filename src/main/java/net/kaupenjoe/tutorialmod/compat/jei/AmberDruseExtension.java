package net.kaupenjoe.tutorialmod.compat.jei;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.ingredient.ICraftingGridHelper;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.extensions.vanilla.crafting.ICraftingCategoryExtension;
import net.kaupenjoe.tutorialmod.compat.thaumaturge.AmberDruseRecipe;
import net.kaupenjoe.tutorialmod.item.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class AmberDruseExtension implements ICraftingCategoryExtension<AmberDruseRecipe> {
    @Override
    public int getWidth(RecipeHolder<AmberDruseRecipe> holder) {
        return holder.value().getWidth();
    }

    @Override
    public int getHeight(RecipeHolder<AmberDruseRecipe> holder) {
        return holder.value().getHeight();
    }

    @Override
    public void setRecipe(RecipeHolder<AmberDruseRecipe> holder, IRecipeLayoutBuilder builder,
                          ICraftingGridHelper grid, IFocusGroup focuses) {
        var ingredients = holder.value().getIngredients();
        List<List<ItemStack>> inputs = new ArrayList<>(ingredients.size());
        int offset = 0;
        for (var ingredient : ingredients) {
            // Different starting points show a mixed craft while preserving every alternative.
            var options = new ArrayList<>(List.of(ingredient.getItems()));
            if (options.size() > 1) {
                Collections.rotate(options, -offset++);
            }
            inputs.add(options);
        }

        grid.createAndSetInputs(builder, inputs, getWidth(holder), getHeight(holder));
        grid.createAndSetOutputs(builder, List.of(ModItems.AMBER_DRUSE.toStack()))
                .addRichTooltipCallback((slot, tooltip) -> {
                    tooltip.add(Component.translatable("jei.tutorialmod.druse.layout"));
                    tooltip.add(Component.translatable("jei.tutorialmod.druse.aspects"));
                });
    }

    @Override
    public void onDisplayedIngredientsUpdate(RecipeHolder<AmberDruseRecipe> holder,
                                             List<IRecipeSlotDrawable> slots, IFocusGroup focuses) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;

        List<ItemStack> inputs = new ArrayList<>(9);
        IRecipeSlotDrawable output = null;
        for (var slot : slots) {
            if (slot.getRole() == RecipeIngredientRole.INPUT) {
                inputs.add(slot.getDisplayedItemStack().orElse(ItemStack.EMPTY));
            } else if (slot.getRole() == RecipeIngredientRole.OUTPUT) {
                output = slot;
            }
        }
        if (output == null || inputs.size() != getWidth(holder) * getHeight(holder)) return;

        // Use the very same recipe as the server, including its color sorting and aspect checks.
        var input = CraftingInput.of(getWidth(holder), getHeight(holder), inputs);
        ItemStack result = holder.value().assemble(input, level.registryAccess());
        output.clearDisplayOverrides();
        if (!result.isEmpty()) {
            output.createDisplayOverrides().addItemStack(result);
        }
    }
}

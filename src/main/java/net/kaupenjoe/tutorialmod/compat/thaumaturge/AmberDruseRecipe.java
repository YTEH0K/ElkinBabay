package net.kaupenjoe.tutorialmod.compat.thaumaturge;

import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCrystalAccess;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.kaupenjoe.tutorialmod.TutorialMod;
import net.kaupenjoe.tutorialmod.item.ModItems;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class AmberDruseRecipe extends ShapedRecipe {
    private static final String THAUMATURGE = "thaumaturge";
    public static final int CRYSTALS = 8;
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, TutorialMod.MOD_ID);
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<List<Integer>>> COLORS =
            COMPONENTS.registerComponentType("druse_colors", builder ->
                    builder.persistent(Codec.intRange(0, 0xFFFFFF).listOf(CRYSTALS, CRYSTALS)));

    private static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, TutorialMod.MOD_ID);
    private static final DeferredHolder<RecipeSerializer<?>, Serializer> SERIALIZER =
            SERIALIZERS.register("amber_druse", Serializer::new);

    public static void register(IEventBus bus) {
        COMPONENTS.register(bus);
        SERIALIZERS.register(bus);
    }

    private AmberDruseRecipe(CraftingBookCategory category, Ingredient crystals) {
        super("", category, ShapedRecipePattern.of(Map.of(
                'A', Ingredient.of(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath(THAUMATURGE, "amber"))),
                'C', crystals
        ), "CCC", "CAC", "CCC"), ModItems.AMBER_DRUSE.get().getDefaultInstance());
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return SERIALIZER.get();
    }

    @Override
    public boolean matches(CraftingInput input, Level level) {
        return validIngredients(input, null);
    }

    @Override
    public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
        List<Integer> colors = new ArrayList<>(CRYSTALS);
        if (!validIngredients(input, colors)) {
            return ItemStack.EMPTY;
        }
        // Identical mixes stack regardless of the order in the crafting grid.
        colors.sort(Integer::compare);
        ItemStack result = super.assemble(input, registries);
        result.set(COLORS.get(), List.copyOf(colors));
        return result;
    }

    private boolean validIngredients(CraftingInput input, List<Integer> colors) {
        if (!pattern.matches(input) || !ModList.get().isLoaded(THAUMATURGE)) {
            return false;
        }
        for (int slot = 0; slot < 9; slot++) {
            if (slot == 4) continue;
            int color = CrystalAccess.color(input.getItem(slot));
            if (color < 0) return false;
            if (colors != null) colors.add(color);
        }
        return true;
    }

    // Each alternative carries its aspect component, including in the recipe book and on the client.
    private static final class Serializer implements RecipeSerializer<AmberDruseRecipe> {
        private static final MapCodec<AmberDruseRecipe> CODEC = RecordCodecBuilder.mapCodec(builder ->
                builder.group(
                        CraftingBookCategory.CODEC.fieldOf("category").forGetter(AmberDruseRecipe::category),
                        Ingredient.CODEC_NONEMPTY.fieldOf("crystals").forGetter(recipe -> recipe.getIngredients().getFirst())
                ).apply(builder, AmberDruseRecipe::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, AmberDruseRecipe> STREAM_CODEC = StreamCodec.composite(
                CraftingBookCategory.STREAM_CODEC, AmberDruseRecipe::category,
                Ingredient.CONTENTS_STREAM_CODEC, recipe -> recipe.getIngredients().getFirst(),
                AmberDruseRecipe::new);

        @Override
        public MapCodec<AmberDruseRecipe> codec() {
            return CODEC;
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, AmberDruseRecipe> streamCodec() {
            return STREAM_CODEC;
        }
    }

    // Only load the optional API when an actual Thaumaturge recipe is evaluated.
    private static final class CrystalAccess {
        static int color(ItemStack stack) {
            var aspect = EssentiaCrystalAccess.aspect(stack);
            return aspect == null || !aspect.isBound() ? -1 : aspect.value().color() & 0xFFFFFF;
        }
    }
}

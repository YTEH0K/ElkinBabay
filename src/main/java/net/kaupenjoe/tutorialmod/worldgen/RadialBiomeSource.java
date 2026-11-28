
package net.kaupenjoe.tutorialmod.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSource;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;
import net.neoforged.neoforge.common.Tags;

import java.util.stream.Stream;

public class RadialBiomeSource extends BiomeSource {

    private static final ResourceKey<Biome> FORGOTTEN_FOREST =
            createBiomeKey("biomeswevegone", "forgotten_forest");

    private static final ResourceKey<Biome> CRAG_GARDENS =
            createBiomeKey("biomeswevegone", "crag_gardens");

    public static final MapCodec<RadialBiomeSource> CODEC =
            RecordCodecBuilder.mapCodec(instance ->
                    instance.group(
                            RegistryOps.retrieveGetter(Registries.BIOME),
                            RegistryOps.retrieveGetter(
                                    Registries.MULTI_NOISE_BIOME_SOURCE_PARAMETER_LIST
                            )
                    ).apply(instance, RadialBiomeSource::new)
            );

    private final HolderGetter<Biome> biomes;
    private final MultiNoiseBiomeSource overworldBiomeSource;

    public RadialBiomeSource(
            HolderGetter<Biome> biomes,
            HolderGetter<MultiNoiseBiomeSourceParameterList> biomeParameters
    ) {
        this.biomes = biomes;

        this.overworldBiomeSource = MultiNoiseBiomeSource.createFromPreset(
                biomeParameters.getOrThrow(
                        MultiNoiseBiomeSourceParameterLists.OVERWORLD
                )
        );
    }

    private static ResourceKey<Biome> createBiomeKey(
            String modId,
            String biomeId
    ) {
        return ResourceKey.create(
                Registries.BIOME,
                ResourceLocation.fromNamespaceAndPath(modId, biomeId)
        );
    }

    private Holder<Biome> getBiomeOrOcean(ResourceKey<Biome> biomeKey) {
        return biomes.get(biomeKey)
                .orElseGet(() -> biomes.getOrThrow(Biomes.OCEAN));
    }

    private static boolean isCaveBiome(Holder<Biome> biome) {
        return biome.is(Biomes.LUSH_CAVES)
                || biome.is(Biomes.DRIPSTONE_CAVES)
                || biome.is(Biomes.DEEP_DARK)
                || biome.is(Tags.Biomes.IS_CAVE);
    }

    @Override
    protected MapCodec<? extends BiomeSource> codec() {
        return CODEC;
    }

    @Override
    protected Stream<Holder<Biome>> collectPossibleBiomes() {
        return Stream.concat(
                Stream.of(
                        getBiomeOrOcean(FORGOTTEN_FOREST),
                        getBiomeOrOcean(CRAG_GARDENS),
                        biomes.getOrThrow(Biomes.DEEP_FROZEN_OCEAN)
                ),
                overworldBiomeSource.possibleBiomes().stream()
                        .filter(RadialBiomeSource::isCaveBiome)
        ).distinct();
    }

    @Override
    public Holder<Biome> getNoiseBiome(
            int x,
            int y,
            int z,
            Climate.Sampler sampler
    ) {
        Holder<Biome> undergroundBiome =
                overworldBiomeSource.getNoiseBiome(x, y, z, sampler);

        if (isCaveBiome(undergroundBiome)) {
            return undergroundBiome;
        }

        double blockX = x * 4.0D;
        double blockZ = z * 4.0D;

        double distance = Math.sqrt(
                blockX * blockX + blockZ * blockZ
        );

        if (distance <= 800.0D) {
            return getBiomeOrOcean(FORGOTTEN_FOREST);
        }

        if (distance <= 1000.0D) {
            return getBiomeOrOcean(CRAG_GARDENS);
        }

        return biomes.getOrThrow(Biomes.DEEP_FROZEN_OCEAN);
    }
}

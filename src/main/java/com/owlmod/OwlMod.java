package com.owlmod;

import com.owlmod.entity.ModEntities;
import com.owlmod.entity.OwlEntity;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.itemgroup.v1.ItemGroupEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;

public class OwlMod implements ModInitializer {
    public static final String MOD_ID = "owlmod";

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    public static final Item OWL_SPAWN_EGG = Registry.register(
            BuiltInRegistries.ITEM, id("owl_spawn_egg"),
            new SpawnEggItem(ModEntities.OWL, 0x8B6B4A, 0xD9C9A8, new Item.Properties()));

    @Override
    public void onInitialize() {
        FabricDefaultAttributeRegistry.register(ModEntities.OWL, OwlEntity.createAttributes());

        SpawnPlacements.register(ModEntities.OWL, SpawnPlacementTypes.ON_GROUND,
                Heightmap.Types.MOTION_BLOCKING, OwlEntity::checkOwlSpawnRules);

        // Aparece en bosques y taigas (solo de noche, ver OwlEntity.checkOwlSpawnRules)
        BiomeModifications.addSpawn(
                BiomeSelectors.tag(BiomeTags.IS_FOREST).or(BiomeSelectors.tag(BiomeTags.IS_TAIGA)),
                MobCategory.AMBIENT, ModEntities.OWL, 10, 1, 2);

        ItemGroupEvents.modifyEntriesEvent(CreativeModeTabs.SPAWN_EGGS)
                .register(entries -> entries.accept(OWL_SPAWN_EGG));
    }
}

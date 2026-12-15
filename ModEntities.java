package com.owlmod.entity;

import com.owlmod.OwlMod;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public class ModEntities {
    public static final EntityType<OwlEntity> OWL = Registry.register(
            BuiltInRegistries.ENTITY_TYPE, OwlMod.id("owl"),
            EntityType.Builder.of(OwlEntity::new, MobCategory.AMBIENT)
                    .sized(0.6F, 1.1F)
                    .passengerAttachments(-0.35F)
                    .clientTrackingRange(8)
                    .build("owl"));
}

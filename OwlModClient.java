package com.owlmod.client;

import com.owlmod.entity.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class OwlModClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityModelLayerRegistry.registerModelLayer(OwlModel.LAYER_LOCATION, OwlModel::createBodyLayer);
        EntityRendererRegistry.register(ModEntities.OWL, OwlRenderer::new);
    }
}

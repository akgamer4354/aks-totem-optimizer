package com.akg4mer.akstotemoptimizer.update;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.util.Identifier;

public final class UpdateAnnouncementClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.CHAT,
            Identifier.of("akstotemoptimizer", "update_announcement"),
            UpdateAnnouncement::render
        );
        UpdateAnnouncement.checkForUpdate();
    }
}
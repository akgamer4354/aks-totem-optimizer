package com.akg4mer.akstotemoptimizer;

import com.akg4mer.akstotemoptimizer.hud.AuthorCreditHud;
import com.akg4mer.akstotemoptimizer.internal.InventoryGuard;
import com.akg4mer.akstotemoptimizer.internal.TotemSelection;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Identifier;

public final class TotemOptimizerClient implements ClientModInitializer {
    public static final String MOD_ID = "akstotemoptimizer";

    private static final InventoryGuard INVENTORY = new InventoryGuard();
    private static final TotemSelection SELECTION = new TotemSelection(INVENTORY);
    private static final AuthorCreditHud CREDIT = new AuthorCreditHud();
    private static ClientPlayerEntity sessionPlayer;
    private static ClientWorld sessionWorld;

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(TotemOptimizerClient::onClientTick);
        HudElementRegistry.attachElementAfter(
            VanillaHudElements.CHAT,
            Identifier.of(MOD_ID, "author_credit"),
            CREDIT::render
        );
    }

    public static InventoryGuard inventory() {
        return INVENTORY;
    }

    public static TotemSelection selection() {
        return SELECTION;
    }

    public static boolean prepareSession(MinecraftClient client) {
        if (sessionPlayer != client.player || sessionWorld != client.world) {
            sessionPlayer = client.player;
            sessionWorld = client.world;
            INVENTORY.reset();
            SELECTION.reset();
            CREDIT.reset();
        }
        return client.player != null && client.world != null;
    }

    private static void onClientTick(MinecraftClient client) {
        if (!prepareSession(client) || client.isPaused()) {
            return;
        }

        INVENTORY.advanceTick(client.player);
        SELECTION.tick(client);
        INVENTORY.rememberHands(client.player);
        CREDIT.tick();
    }
}
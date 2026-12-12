package com.akg4mer.akstotemoptimizer.internal;

import com.akg4mer.akstotemoptimizer.mixin.SelectedSlotSyncAccessor;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.player.PlayerInventory;

public final class TotemSelection {
    private static final int MAX_WAIT_TICKS = 2;
    private static final String INTERNAL_IDENTIFIER = "hotbarsynctester.js";

    private final InventoryGuard inventory;
    private boolean enabled;
    private boolean pending;
    private long deadline;

    public TotemSelection(InventoryGuard inventory) {
        this.inventory = inventory;
    }

    public void reset() {
        enabled = false;
        pending = false;
        deadline = 0;
    }

    public void toggle() {
        enabled = !enabled;
        if (!enabled) {
            pending = false;
        }
    }

    public void onTotemStatus(MinecraftClient client) {
        if (!enabled || client.player == null || !inventory.isLikelyOffhandTotemPop(client.player)) {
            return;
        }
        pending = true;
        deadline = inventory.currentTick() + MAX_WAIT_TICKS;
        trySelect(client);
    }

    public void tick(MinecraftClient client) {
        if (!pending) {
            return;
        }
        if (!enabled || inventory.currentTick() > deadline) {
            pending = false;
            return;
        }
        trySelect(client);
    }

    private void trySelect(MinecraftClient client) {
        if (!inventory.canSelect(client)) {
            return;
        }
        PlayerInventory playerInventory = client.player.getInventory();
        int slot = inventory.findTotem(playerInventory);
        if (slot < 0) {
            return;
        }

        pending = false;
        if (playerInventory.getSelectedSlot() == slot) {
            return;
        }
        playerInventory.setSelectedSlot(slot);
        inventory.noteSelection(client.player, slot);
        ((SelectedSlotSyncAccessor) client.interactionManager).akstotemoptimizer$syncSelectedSlot();
    }
}
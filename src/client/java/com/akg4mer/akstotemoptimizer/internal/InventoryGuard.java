package com.akg4mer.akstotemoptimizer.internal;

import java.util.Arrays;
import java.util.List;
import net.minecraft.client.MinecraftClient;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.network.packet.s2c.play.EntityEquipmentUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.SetPlayerInventoryS2CPacket;
import net.minecraft.screen.ScreenHandler;
import net.minecraft.screen.slot.Slot;
import net.minecraft.screen.slot.SlotActionType;

public final class InventoryGuard {
    private static final int OFFHAND_TRACK = PlayerInventory.HOTBAR_SIZE;
    private static final int TRACKED_SLOTS = PlayerInventory.HOTBAR_SIZE + 1;
    private static final int QUIET_TICKS = 2;
    private static final int PREDICTION_LIFETIME = 20;

    private final ItemStack[] serverStacks = new ItemStack[TRACKED_SLOTS];
    private final ItemStack[] predictedStacks = new ItemStack[TRACKED_SLOTS];
    private final long[] predictionExpires = new long[TRACKED_SLOTS];
    private final ItemStack[] beforeClick = new ItemStack[TRACKED_SLOTS];

    private long tick;
    private long quietUntil;
    private long recoveryUntil;
    private int lastRevisionSyncId = -1;
    private int lastRevision = -1;
    private boolean capturingClick;
    private int capturedSyncId;

    private long lastSwapTick = -100;
    private ItemStack lastSwapMain = ItemStack.EMPTY;
    private ItemStack lastSwapOffhand = ItemStack.EMPTY;

    private boolean previousOffhandTotem;
    private boolean previousMainProtection;
    private int previousSelectedSlot = -1;
    private long offhandLossTick = -100;
    private long mainProtectionLossTick = -100;
    private int pendingSelection = -1;
    private long selectionExpires;

    public void reset() {
        Arrays.fill(serverStacks, null);
        Arrays.fill(predictedStacks, null);
        Arrays.fill(predictionExpires, 0);
        Arrays.fill(beforeClick, null);
        tick = 0;
        quietUntil = 0;
        recoveryUntil = 0;
        lastRevisionSyncId = -1;
        lastRevision = -1;
        capturingClick = false;
        capturedSyncId = -1;
        lastSwapTick = -100;
        lastSwapMain = ItemStack.EMPTY;
        lastSwapOffhand = ItemStack.EMPTY;
        previousOffhandTotem = false;
        previousMainProtection = false;
        previousSelectedSlot = -1;
        offhandLossTick = -100;
        mainProtectionLossTick = -100;
        pendingSelection = -1;
        selectionExpires = 0;
        InventorySyncDiagnostics.record(tick, "session-reset", "local inventory observations reset");
    }

    public void advanceTick(PlayerEntity player) {
        tick++;
        for (int i = 0; i < TRACKED_SLOTS; i++) {
            if (predictedStacks[i] != null && tick > predictionExpires[i]) {
                predictedStacks[i] = null;
            }
        }
        if (pendingSelection >= 0 && (tick > selectionExpires || player.getInventory().getSelectedSlot() != pendingSelection)) {
            pendingSelection = -1;
        }
        InventorySyncDiagnostics.tick(tick);
    }

    public void rememberHands(PlayerEntity player) {
        previousOffhandTotem = isProtectingTotem(player.getOffHandStack());
        previousMainProtection = hasDeathProtection(player.getMainHandStack());
        int selectedSlot = player.getInventory().getSelectedSlot();
        if (previousSelectedSlot >= 0 && previousSelectedSlot != selectedSlot
            && (pendingSelection != selectedSlot || tick > selectionExpires)) {
            InventorySyncDiagnostics.record(
                tick,
                "client-observed-hotbar-slot",
                "from=" + previousSelectedSlot + ",to=" + selectedSlot
            );
        }
        previousSelectedSlot = selectedSlot;
    }

    public long currentTick() {
        return tick;
    }

    public boolean beforeClick(PlayerEntity player, int syncId, int slotId, int button, SlotActionType action) {
        capturingClick = false;
        ScreenHandler handler = player.currentScreenHandler;
        if (handler.syncId != syncId) {
            return true;
        }

        if (lastRevisionSyncId == syncId && handler.getRevision() != lastRevision) {
            recoveryUntil = Math.max(recoveryUntil, tick + QUIET_TICKS);
        }

        PlayerInventory inventory = player.getInventory();
        int offhandSlot = handler.getSlotIndex(inventory, PlayerInventory.OFF_HAND_SLOT).orElse(-1);
        boolean touchesOffhand = (offhandSlot >= 0 && slotId == offhandSlot)
            || (action == SlotActionType.SWAP && button == PlayerInventory.OFF_HAND_SLOT);
        ItemStack offhand = inventory.getStack(PlayerInventory.OFF_HAND_SLOT);
        ItemStack cursor = handler.getCursorStack();
        ItemStack clicked = slotId >= 0 && slotId < handler.slots.size()
            ? handler.getSlot(slotId).getStack() : ItemStack.EMPTY;

        if (touchesOffhand && (isTotem(offhand) || isTotem(cursor) || isTotem(clicked))) {
            quietUntil = Math.max(quietUntil, tick + QUIET_TICKS);
            InventorySyncDiagnostics.record(
                tick,
                "offhand-inventory-action",
                "slot=" + slotId + ",button=" + button + ",action=" + action.name()
            );
        }

        for (int i = 0; i < TRACKED_SLOTS; i++) {
            beforeClick[i] = inventory.getStack(inventoryIndex(i)).copy();
        }
        capturedSyncId = syncId;
        capturingClick = true;
        return true;
    }

    public void afterClick(PlayerEntity player, int syncId) {
        if (!capturingClick || capturedSyncId != syncId) {
            return;
        }
        capturingClick = false;
        PlayerInventory inventory = player.getInventory();
        for (int i = 0; i < TRACKED_SLOTS; i++) {
            ItemStack current = inventory.getStack(inventoryIndex(i));
            if (!ItemStack.areEqual(beforeClick[i], current)) {
                serverStacks[i] = null;
                predictedStacks[i] = current.copy();
                predictionExpires[i] = tick + PREDICTION_LIFETIME;
                quietUntil = Math.max(quietUntil, tick + QUIET_TICKS);
                InventorySyncDiagnostics.record(tick, "client-inventory-prediction", "trackedSlot=" + i);
            }
            beforeClick[i] = null;
        }
    }

    public boolean allowHandSwap(PlayerEntity player) {
        ItemStack main = player.getMainHandStack();
        ItemStack offhand = player.getOffHandStack();
        if (!isTotem(main) && !isTotem(offhand)) {
            return true;
        }
        if (tick - lastSwapTick < QUIET_TICKS
            && ItemStack.areEqual(main, lastSwapMain)
            && ItemStack.areEqual(offhand, lastSwapOffhand)) {
            return false;
        }

        lastSwapTick = tick;
        lastSwapMain = main.copy();
        lastSwapOffhand = offhand.copy();
        int selected = player.getInventory().getSelectedSlot();
        serverStacks[selected] = null;
        serverStacks[OFFHAND_TRACK] = null;
        predictedStacks[selected] = null;
        predictedStacks[OFFHAND_TRACK] = null;
        quietUntil = Math.max(quietUntil, tick + QUIET_TICKS);
        return true;
    }

    public void onInventory(PlayerEntity player, InventoryS2CPacket packet) {
        ScreenHandler handler = handlerFor(player, packet.syncId());
        if (handler == null) {
            return;
        }
        rememberRevision(packet.syncId(), packet.revision());
        List<ItemStack> contents = packet.contents();
        InventorySyncDiagnostics.record(
            tick,
            "server-inventory-update",
            "syncId=" + packet.syncId() + ",revision=" + packet.revision() + ",entries=" + contents.size()
        );
        int count = Math.min(handler.slots.size(), contents.size());
        for (int i = 0; i < count; i++) {
            observeHandlerSlot(player, handler, i, contents.get(i));
        }
    }

    public void onSlotUpdate(PlayerEntity player, ScreenHandlerSlotUpdateS2CPacket packet) {
        ScreenHandler handler = handlerFor(player, packet.getSyncId());
        if (handler == null) {
            return;
        }
        rememberRevision(packet.getSyncId(), packet.getRevision());
        InventorySyncDiagnostics.record(
            tick,
            "server-slot-update",
            "syncId=" + packet.getSyncId() + ",revision=" + packet.getRevision() + ",slot=" + packet.getSlot()
        );
        observeHandlerSlot(player, handler, packet.getSlot(), packet.getStack());
    }

    public void onPlayerInventoryUpdate(PlayerEntity player, SetPlayerInventoryS2CPacket packet) {
        int tracked = trackedIndex(packet.slot());
        if (tracked >= 0) {
            InventorySyncDiagnostics.record(tick, "server-player-inventory-update", "slot=" + packet.slot());
            observeServerStack(player, tracked, packet.contents());
        }
    }

    public void onEquipmentUpdate(PlayerEntity player, EntityEquipmentUpdateS2CPacket packet) {
        if (packet.getEntityId() != player.getId()) {
            return;
        }
        InventorySyncDiagnostics.record(
            tick,
            "server-equipment-update",
            "entries=" + packet.getEquipmentList().size()
        );
        for (var entry : packet.getEquipmentList()) {
            if (entry.getFirst() == EquipmentSlot.OFFHAND) {
                observeServerStack(player, OFFHAND_TRACK, entry.getSecond());
            } else if (entry.getFirst() == EquipmentSlot.MAINHAND && !hasDeathProtection(entry.getSecond())) {
                int selected = player.getInventory().getSelectedSlot();
                ItemStack lastServer = serverStacks[selected];
                if ((previousSelectedSlot == selected && previousMainProtection)
                    || (lastServer != null && hasDeathProtection(lastServer))) {
                    mainProtectionLossTick = tick;
                }
            }
        }
    }

    public void onServerSelectedSlot(int slot) {
        if (slot < 0 || slot >= PlayerInventory.HOTBAR_SIZE) {
            return;
        }
        InventorySyncDiagnostics.record(tick, "server-observed-hotbar-slot", "slot=" + slot);
        if (pendingSelection >= 0 && tick <= selectionExpires && pendingSelection != slot) {
            InventorySyncDiagnostics.reportAnomaly(
                tick,
                "server-observed hotbar slot " + slot + " while a client selection of " + pendingSelection + " was pending"
            );
            recoveryUntil = Math.max(recoveryUntil, tick + QUIET_TICKS);
        }
        pendingSelection = -1;
    }

    public boolean isLikelyOffhandTotemPop(PlayerEntity player) {
        int selected = player.getInventory().getSelectedSlot();
        if (hasDeathProtection(player.getMainHandStack())
            || (previousSelectedSlot == selected && previousMainProtection)
            || tick - mainProtectionLossTick <= 1) {
            return false;
        }
        if (isProtectingTotem(player.getOffHandStack())) {
            InventorySyncDiagnostics.record(tick, "totem-status-candidate", "offhand still contains a protective totem");
            return true;
        }
        boolean recentOffhandLoss = tick - offhandLossTick <= 1 && tick >= quietUntil;
        if (recentOffhandLoss) {
            InventorySyncDiagnostics.record(tick, "totem-status-candidate", "recent server-observed offhand loss");
        }
        return recentOffhandLoss;
    }

    public boolean canSelect(MinecraftClient client) {
        return client.player != null && client.interactionManager != null && client.currentScreen == null
            && client.player.currentScreenHandler == client.player.playerScreenHandler
            && tick >= quietUntil && tick >= recoveryUntil;
    }

    public int findTotem(PlayerInventory inventory) {
        for (int slot = 0; slot < PlayerInventory.HOTBAR_SIZE; slot++) {
            ItemStack current = inventory.getStack(slot);
            if (!isTotem(current)) {
                continue;
            }
            ItemStack server = serverStacks[slot];
            if (server != null && ItemStack.areEqual(server, current)) {
                return slot;
            }
        }
        return -1;
    }

    public void noteSelection(PlayerEntity player, int slot) {
        pendingSelection = slot;
        selectionExpires = tick + PREDICTION_LIFETIME;
        InventorySyncDiagnostics.record(tick, "automatic-hotbar-selection", "slot=" + slot);
        rememberHands(player);
    }

    private void rememberRevision(int syncId, int revision) {
        lastRevisionSyncId = syncId;
        lastRevision = revision;
    }

    private void observeHandlerSlot(PlayerEntity player, ScreenHandler handler, int slotIndex, ItemStack stack) {
        if (slotIndex < 0 || slotIndex >= handler.slots.size()) {
            return;
        }
        Slot slot = handler.getSlot(slotIndex);
        if (slot.inventory != player.getInventory()) {
            return;
        }
        int tracked = trackedIndex(slot.getIndex());
        if (tracked >= 0) {
            observeServerStack(player, tracked, stack);
        }
    }

    private void observeServerStack(PlayerEntity player, int tracked, ItemStack stack) {
        ItemStack oldServer = serverStacks[tracked];
        if (tracked == OFFHAND_TRACK && !isProtectingTotem(stack)
            && (previousOffhandTotem || (oldServer != null && isProtectingTotem(oldServer)))) {
            offhandLossTick = tick;
        }
        int selected = player.getInventory().getSelectedSlot();
        if (tracked == selected && !hasDeathProtection(stack)
            && ((previousSelectedSlot == selected && previousMainProtection)
                || (oldServer != null && hasDeathProtection(oldServer)))) {
            mainProtectionLossTick = tick;
        }

        ItemStack expected = predictedStacks[tracked];
        if (expected != null && tick <= predictionExpires[tracked] && !ItemStack.areEqual(expected, stack)) {
            InventorySyncDiagnostics.reportAnomaly(
                tick,
                "server inventory correction at tracked slot " + tracked + " (predicted "
                    + stackKind(expected) + ", observed " + stackKind(stack) + ")"
            );
            recoveryUntil = Math.max(recoveryUntil, tick + QUIET_TICKS);
        }
        predictedStacks[tracked] = null;
        serverStacks[tracked] = stack.copy();
    }

    private static ScreenHandler handlerFor(PlayerEntity player, int syncId) {
        if (player.playerScreenHandler.syncId == syncId) {
            return player.playerScreenHandler;
        }
        if (player.currentScreenHandler.syncId == syncId) {
            return player.currentScreenHandler;
        }
        return null;
    }

    private static int inventoryIndex(int tracked) {
        return tracked == OFFHAND_TRACK ? PlayerInventory.OFF_HAND_SLOT : tracked;
    }

    private static int trackedIndex(int inventoryIndex) {
        if (inventoryIndex >= 0 && inventoryIndex < PlayerInventory.HOTBAR_SIZE) {
            return inventoryIndex;
        }
        return inventoryIndex == PlayerInventory.OFF_HAND_SLOT ? OFFHAND_TRACK : -1;
    }

    private static boolean isTotem(ItemStack stack) {
        return stack.isOf(Items.TOTEM_OF_UNDYING);
    }

    private static String stackKind(ItemStack stack) {
        if (stack.isEmpty()) {
            return "empty";
        }
        return isTotem(stack) ? "totem" : "other item";
    }

    private static boolean hasDeathProtection(ItemStack stack) {
        return !stack.isEmpty() && stack.contains(DataComponentTypes.DEATH_PROTECTION);
    }

    private static boolean isProtectingTotem(ItemStack stack) {
        return isTotem(stack) && hasDeathProtection(stack);
    }
}
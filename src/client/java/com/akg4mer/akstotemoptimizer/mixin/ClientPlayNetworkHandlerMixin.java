package com.akg4mer.akstotemoptimizer.mixin;

import com.akg4mer.akstotemoptimizer.TotemOptimizerClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.EntityEquipmentUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.network.packet.s2c.play.InventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.ScreenHandlerSlotUpdateS2CPacket;
import net.minecraft.network.packet.s2c.play.SetPlayerInventoryS2CPacket;
import net.minecraft.network.packet.s2c.play.UpdateSelectedSlotS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
public abstract class ClientPlayNetworkHandlerMixin {
    @Inject(method = "onEntityStatus", at = @At("TAIL"))
    private void akstotemoptimizer$onEntityStatus(EntityStatusS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (packet.getStatus() == 35 && TotemOptimizerClient.prepareSession(client)
            && packet.getEntity(client.world) == client.player) {
            TotemOptimizerClient.selection().onTotemStatus(client);
        }
    }

    @Inject(method = "onInventory", at = @At("TAIL"))
    private void akstotemoptimizer$onInventory(InventoryS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.inventory().onInventory(client.player, packet);
        }
    }

    @Inject(method = "onScreenHandlerSlotUpdate", at = @At("TAIL"))
    private void akstotemoptimizer$onSlotUpdate(ScreenHandlerSlotUpdateS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.inventory().onSlotUpdate(client.player, packet);
        }
    }

    @Inject(method = "onSetPlayerInventory", at = @At("TAIL"))
    private void akstotemoptimizer$onPlayerInventory(SetPlayerInventoryS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.inventory().onPlayerInventoryUpdate(client.player, packet);
        }
    }

    @Inject(method = "onEntityEquipmentUpdate", at = @At("TAIL"))
    private void akstotemoptimizer$onEquipment(EntityEquipmentUpdateS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.inventory().onEquipmentUpdate(client.player, packet);
        }
    }

    @Inject(method = "onUpdateSelectedSlot", at = @At("TAIL"))
    private void akstotemoptimizer$onSelectedSlot(UpdateSelectedSlotS2CPacket packet, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.inventory().onServerSelectedSlot(packet.slot());
        }
    }
}
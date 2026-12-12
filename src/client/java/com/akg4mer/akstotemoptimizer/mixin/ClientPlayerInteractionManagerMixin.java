package com.akg4mer.akstotemoptimizer.mixin;

import com.akg4mer.akstotemoptimizer.TotemOptimizerClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.screen.slot.SlotActionType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerInteractionManager.class)
public abstract class ClientPlayerInteractionManagerMixin {
    @Inject(method = "clickSlot", at = @At("HEAD"), cancellable = true)
    private void akstotemoptimizer$beforeClick(int syncId, int slotId, int button, SlotActionType action,
                                               PlayerEntity player, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == client.player && TotemOptimizerClient.prepareSession(client)
            && !TotemOptimizerClient.inventory().beforeClick(player, syncId, slotId, button, action)) {
            ci.cancel();
        }
    }

    @Inject(method = "clickSlot", at = @At("TAIL"))
    private void akstotemoptimizer$afterClick(int syncId, int slotId, int button, SlotActionType action,
                                              PlayerEntity player, CallbackInfo ci) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (player == client.player && TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.inventory().afterClick(player, syncId);
        }
    }
}
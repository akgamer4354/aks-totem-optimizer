package com.akg4mer.akstotemoptimizer.mixin;

import com.akg4mer.akstotemoptimizer.TotemOptimizerClient;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientCommonNetworkHandler;
import net.minecraft.network.packet.Packet;
import net.minecraft.network.packet.c2s.play.PlayerActionC2SPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientCommonNetworkHandler.class)
public abstract class ClientCommonNetworkHandlerMixin {
    @Inject(method = "sendPacket", at = @At("HEAD"), cancellable = true)
    private void akstotemoptimizer$guardHandSwap(Packet<?> packet, CallbackInfo ci) {
        if (!(packet instanceof PlayerActionC2SPacket action)
            || action.getAction() != PlayerActionC2SPacket.Action.SWAP_ITEM_WITH_OFFHAND) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.isOnThread() && client.getNetworkHandler() == (Object) this
            && TotemOptimizerClient.prepareSession(client)
            && !TotemOptimizerClient.inventory().allowHandSwap(client.player)) {
            ci.cancel();
        }
    }
}
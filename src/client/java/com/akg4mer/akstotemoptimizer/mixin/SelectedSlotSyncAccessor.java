package com.akg4mer.akstotemoptimizer.mixin;

import net.minecraft.client.network.ClientPlayerInteractionManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ClientPlayerInteractionManager.class)
public interface SelectedSlotSyncAccessor {
    @Invoker("syncSelectedSlot")
    void akstotemoptimizer$syncSelectedSlot();
}
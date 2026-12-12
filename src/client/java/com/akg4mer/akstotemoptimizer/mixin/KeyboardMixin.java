package com.akg4mer.akstotemoptimizer.mixin;

import com.akg4mer.akstotemoptimizer.TotemOptimizerClient;
import net.minecraft.client.Keyboard;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.KeyInput;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Keyboard.class)
public abstract class KeyboardMixin {
    @Inject(method = "onKey", at = @At("HEAD"))
    private void akstotemoptimizer$onKey(long window, int action, KeyInput input, CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS || input.key() != GLFW.GLFW_KEY_PAGE_DOWN) {
            return;
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (window == client.getWindow().getHandle() && client.currentScreen == null
            && TotemOptimizerClient.prepareSession(client)) {
            TotemOptimizerClient.selection().toggle();
        }
    }
}
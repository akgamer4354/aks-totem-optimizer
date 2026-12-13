package com.akg4mer.akstotemoptimizer.mixin;

import com.akg4mer.akstotemoptimizer.update.UpdateAnnouncement;
import net.minecraft.client.Mouse;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.input.MouseInput;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
public abstract class UpdateCardMouseMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"), cancellable = true)
    private void akstotemoptimizer$handleUpdateClick(long window, MouseInput input, int action, CallbackInfo ci) {
        if (action != GLFW.GLFW_PRESS || input.button() != GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            return;
        }

        MinecraftClient client = MinecraftClient.getInstance();
        if (window != client.getWindow().getHandle() || client.currentScreen != null || client.player == null) {
            return;
        }

        Mouse mouse = (Mouse) (Object) this;
        if (UpdateAnnouncement.handleClick(
            client,
            mouse.getScaledX(client.getWindow()),
            mouse.getScaledY(client.getWindow())
        )) {
            ci.cancel();
        }
    }
}
package com.akg4mer.akstotemoptimizer.hud;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public final class AuthorCreditHud {
    private static final int INTERVAL_TICKS = 2400;
    private static final int DISPLAY_TICKS = 40;
    private static final int FADE_TICKS = 10;
    private static final float SCALE = 0.65F;
    private static final Text CREDIT = Text.literal("mod created by ")
        .formatted(Formatting.DARK_GRAY)
        .append(Text.literal("Akg4mer").formatted(Formatting.GRAY, Formatting.BOLD, Formatting.ITALIC));

    private int elapsedTicks;
    private int remainingTicks;

    public void reset() {
        elapsedTicks = 0;
        remainingTicks = 0;
    }

    public void tick() {
        if (remainingTicks > 0) {
            remainingTicks--;
        }
        if (++elapsedTicks >= INTERVAL_TICKS) {
            elapsedTicks = 0;
            remainingTicks = DISPLAY_TICKS;
        }
    }

    public void render(DrawContext context, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (remainingTicks <= 0 || client.player == null || client.world == null) {
            return;
        }

        float remaining = remainingTicks - tickCounter.getTickProgress(false);
        int alpha = remaining >= FADE_TICKS ? 255 : Math.max(0, (int) (255.0F * remaining / FADE_TICKS));
        if (alpha == 0) {
            return;
        }

        context.getMatrices().pushMatrix();
        context.getMatrices().translate(3.0F, context.getScaledWindowHeight() - 3.0F - client.textRenderer.fontHeight * SCALE);
        context.getMatrices().scale(SCALE, SCALE);
        context.drawTextWithShadow(client.textRenderer, CREDIT, 0, 0, (alpha << 24) | 0xFFFFFF);
        context.getMatrices().popMatrix();
    }
}
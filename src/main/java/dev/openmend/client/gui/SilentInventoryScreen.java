package dev.openmend.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Holds the same input state as the inventory but draws nothing. */
public final class SilentInventoryScreen extends Screen {
    private boolean cancelled;

    public SilentInventoryScreen() {
        super(Component.literal("OpenMend swap"));
    }

    public boolean cancelled() { return cancelled; }

    /** Esc: ask the controller to close on the next permitted tick. */
    @Override
    public void onClose() { cancelled = true; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}
}

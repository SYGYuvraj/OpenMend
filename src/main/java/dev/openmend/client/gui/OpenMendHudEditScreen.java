package dev.openmend.client.gui;

import dev.openmend.client.OpenMendConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class OpenMendHudEditScreen extends Screen {
    private final Screen parent;
    private final OpenMendConfig config = OpenMendConfig.get();
    private boolean dragging;
    private int dragOffsetX;
    private int dragOffsetY;
    private int hudWidth = 210;
    private int hudHeight = 60;

    public OpenMendHudEditScreen(Screen parent) {
        super(Component.literal("Move OpenMend HUD"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        addRenderableWidget(Button.builder(Component.literal("Reset position"), button -> {
            config.hudX = 8;
            config.hudY = 8;
            config.save();
        }).bounds(width / 2 - 104, height - 34, 100, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), button -> onClose())
                .bounds(width / 2 + 4, height - 34, 100, 20).build());
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 20, 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Drag the panel to reposition it. Position is saved locally.",
                width / 2, 34, 0xFFB5C5D3);
        int[] size = OpenMendHudOverlay.draw(graphics, Minecraft.getInstance(), config);
        hudWidth = size[0];
        hudHeight = size[1];
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (super.mouseClicked(event, doubleClick)) return true;
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (button == 0 && mouseX >= config.hudX && mouseX <= config.hudX + hudWidth
                && mouseY >= config.hudY && mouseY <= config.hudY + hudHeight) {
            dragging = true;
            dragOffsetX = (int) mouseX - config.hudX;
            dragOffsetY = (int) mouseY - config.hudY;
            return true;
        }
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY) {
        double mouseX = event.x();
        double mouseY = event.y();
        int button = event.button();
        if (dragging && button == 0) {
            config.hudX = Math.max(0, Math.min(width - hudWidth, (int) mouseX - dragOffsetX));
            config.hudY = Math.max(0, Math.min(height - hudHeight, (int) mouseY - dragOffsetY));
            config.save();
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (event.button() == 0) dragging = false;
        return super.mouseReleased(event);
    }

    @Override
    public void onClose() {
        config.save();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}

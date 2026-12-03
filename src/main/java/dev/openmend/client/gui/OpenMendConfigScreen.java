package dev.openmend.client.gui;

import dev.openmend.client.OpenMendClient;
import dev.openmend.client.OpenMendConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class OpenMendConfigScreen extends Screen {
    private final Screen parent;
    private final OpenMendConfig config = OpenMendConfig.get();

    public OpenMendConfigScreen(Screen parent) {
        super(Component.literal("OpenMend Settings"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int left = this.width / 2 - 155;
        int width = 150;
        int gap = 8;
        int row = Math.max(17, Math.min(25, (Math.max(160, this.height - 100) - 20) / 9));
        int contentHeight = row * 9 + 20;
        int top = Math.max(55, (this.height - contentHeight) / 2 + 18);

        add(left, top, width, "Enabled: " + onOff(config.enabled), this::toggleEnabled);
        add(left + width + gap, top, width, "Preset: " + config.preset.label, this::cyclePreset);
        add(left, top + row, width, "Target: " + config.targetDurability + " (±10)", this::changeTarget);
        add(left + width + gap, top + row, width, "Require Mending: " + onOff(config.requireMending), b -> toggle(b, 0));
        add(left, top + row * 2, width, "Only after mend: " + onOff(config.onlyOnMend), b -> toggle(b, 1));
        add(left + width + gap, top + row * 2, width, "Auto re-equip: " + onOff(config.autoReEquip), b -> toggle(b, 2));
        add(left, top + row * 3, width, "Hold XP bottle: " + onOff(config.requireHoldingXp), b -> toggle(b, 3));
        add(left + width + gap, top + row * 3, width, "Combat safety: " + onOff(config.combatSafety), b -> toggle(b, 4));
        add(left, top + row * 4, width, "XP auto-cap: " + onOff(config.autoCapToXp), b -> toggle(b, 5));
        add(left + width + gap, top + row * 4, width, "Action notices: " + onOff(config.actionBarNotice), b -> toggle(b, 6));
        add(left, top + row * 5, width, "HUD: " + onOff(config.showHud), b -> toggle(b, 7));
        add(left + width + gap, top + row * 5, width, "Edit HUD position", b -> OpenMendClient.openHudEditor());
        add(left, top + row * 6, width, "Instant swap: " + onOff(config.instantSwap), b -> toggle(b, 8));
        add(left + width + gap, top + row * 6, width, "GUI open min: " + config.invOpenFlashMinMs, this::cycleOpenMin);
        add(left, top + row * 7, width, "GUI open max: " + config.invOpenFlashMaxMs, this::cycleOpenMax);
        add(left + width + gap, top + row * 7, width, "GUI equip min: " + config.invEquipMinMs, this::cycleEquipMin);
        add(left, top + row * 8, width, "GUI equip max: " + config.invEquipMaxMs, this::cycleEquipMax);
        add(left + width + gap, top + row * 8, width, "Reset defaults", b -> refreshAfterReset());
        add(left, top + row * 9, width * 2 + gap, "Done", b -> onClose());
    }

    private void add(int x, int y, int width, String label, java.util.function.Consumer<Button> action) {
        addRenderableWidget(Button.builder(Component.literal(label), action::accept)
                .bounds(x, y, width, 20).build());
    }

    private static String onOff(boolean value) { return value ? "ON" : "OFF"; }

    private void toggleEnabled(Button button) {
        config.enabled = !config.enabled;
        config.save();
        button.setMessage(Component.literal("Enabled: " + onOff(config.enabled)));
    }

    private void cyclePreset(Button button) {
        config.cyclePreset();
        refresh(button);
    }

    private void changeTarget(Button button) {
        int next = config.targetDurability + 10;
        if (next > 590) next = 50;
        config.setCustomDurability(next);
        refresh(button);
    }

    private void toggle(Button button, int option) {
        switch (option) {
            case 0 -> config.requireMending = !config.requireMending;
            case 1 -> config.onlyOnMend = !config.onlyOnMend;
            case 2 -> config.autoReEquip = !config.autoReEquip;
            case 3 -> config.requireHoldingXp = !config.requireHoldingXp;
            case 4 -> config.combatSafety = !config.combatSafety;
            case 5 -> config.autoCapToXp = !config.autoCapToXp;
            case 6 -> config.actionBarNotice = !config.actionBarNotice;
            case 7 -> config.showHud = !config.showHud;
            case 8 -> config.instantSwap = !config.instantSwap;
            default -> { return; }
        }
        config.save();
        String prefix = switch (option) {
            case 0 -> "Require Mending: "; case 1 -> "Only after mend: ";
            case 2 -> "Auto re-equip: "; case 3 -> "Hold XP bottle: ";
            case 4 -> "Combat safety: "; case 5 -> "XP auto-cap: ";
            case 6 -> "Action notices: "; case 8 -> "Instant swap: "; default -> "HUD: ";
        };
        boolean value = switch (option) {
            case 0 -> config.requireMending; case 1 -> config.onlyOnMend;
            case 2 -> config.autoReEquip; case 3 -> config.requireHoldingXp;
            case 4 -> config.combatSafety; case 5 -> config.autoCapToXp;
            case 6 -> config.actionBarNotice; case 8 -> config.instantSwap; default -> config.showHud;
        };
        button.setMessage(Component.literal(prefix + onOff(value)));
    }

    private void cycleOpenMin(Button button) {
        int next = config.invOpenFlashMinMs + 10;
        if (next > config.invOpenFlashMaxMs) next = 50;
        config.setInvOpenFlashRange(next, config.invOpenFlashMaxMs);
        button.setMessage(Component.literal("GUI open min: " + config.invOpenFlashMinMs));
    }

    private void cycleOpenMax(Button button) {
        int next = config.invOpenFlashMaxMs + 10;
        if (next > 1000) next = config.invOpenFlashMinMs;
        config.setInvOpenFlashRange(config.invOpenFlashMinMs, next);
        button.setMessage(Component.literal("GUI open max: " + config.invOpenFlashMaxMs));
    }

    private void cycleEquipMin(Button button) {
        int next = config.invEquipMinMs + 10;
        if (next > config.invEquipMaxMs) next = 20;
        config.setInvEquipRange(next, config.invEquipMaxMs);
        button.setMessage(Component.literal("GUI equip min: " + config.invEquipMinMs));
    }

    private void cycleEquipMax(Button button) {
        int next = config.invEquipMaxMs + 10;
        if (next > 1000) next = config.invEquipMinMs;
        config.setInvEquipRange(config.invEquipMinMs, next);
        button.setMessage(Component.literal("GUI equip max: " + config.invEquipMaxMs));
    }

    private void refreshAfterReset() {
        config.resetDefaults();
        if (this.minecraft != null) this.minecraft.setScreen(new OpenMendConfigScreen(parent));
    }

    private void refresh(Button ignored) {
        if (this.minecraft != null) this.minecraft.setScreen(new OpenMendConfigScreen(parent));
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, width, height, 0xD90B1018);
        graphics.fill(width / 2 - 166, Math.max(15, height / 2 - 204),
                width / 2 + 166, Math.min(height - 15, height / 2 + 204), 0xFF18212C);
        graphics.drawCenteredString(font, title, width / 2, Math.max(22, height / 2 - 194), 0xFFFFFFFF);
        graphics.drawCenteredString(font, "Local-only settings · No HWID · No network calls",
                width / 2, Math.max(35, height / 2 - 178), 0xFF9FC7D8);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public void onClose() {
        config.save();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}

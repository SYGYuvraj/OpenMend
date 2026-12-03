package dev.openmend.client.gui;

import dev.openmend.client.MendingController;
import dev.openmend.client.OpenMendClient;
import dev.openmend.client.OpenMendConfig;
import dev.openmend.client.SwapPlanner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.Locale;
import java.util.function.Supplier;

public final class OpenMendConfigScreen extends Screen {
    private final Screen parent;
    private final OpenMendConfig config = OpenMendConfig.get();
    private final boolean swapPage;
    private int cell;

    public OpenMendConfigScreen(Screen parent) {
        this(parent, false);
    }

    private OpenMendConfigScreen(Screen parent, boolean swapPage) {
        super(Component.literal(swapPage ? "OpenMend: Swapping" : "OpenMend: General"));
        this.parent = parent;
        this.swapPage = swapPage;
    }

    @Override
    protected void init() {
        cell = 0;
        if (swapPage) initSwapping(); else initGeneral();
        int y = height - 28;
        addRenderableWidget(Button.builder(Component.literal(swapPage ? "General" : "Swapping"),
                b -> Minecraft.getInstance().setScreen(new OpenMendConfigScreen(parent, !swapPage)))
                .bounds(width / 2 - 154, y, 150, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Done"), b -> onClose())
                .bounds(width / 2 + 4, y, 150, 20).build());
    }

    private void initGeneral() {
        option(() -> "Enabled: " + onOff(config.enabled), () -> config.enabled = !config.enabled);
        option(() -> "Preset: " + config.preset.label, config::cyclePreset);
        option(() -> "Target durability: " + config.targetDurability,
                () -> config.setCustomDurability(config.targetDurability >= 590 ? 50 : config.targetDurability + 10));
        option(() -> "Require Mending: " + onOff(config.requireMending),
                () -> config.requireMending = !config.requireMending);
        option(() -> "Limit goals to XP: " + onOff(config.autoCapToXp),
                () -> config.autoCapToXp = !config.autoCapToXp);
        option(() -> "Distribution: " + distributionLabel(), () -> {
            SwapPlanner.Distribution[] values = SwapPlanner.Distribution.values();
            config.distribution = values[(config.distribution.ordinal() + 1) % values.length];
        });
        option(() -> "Notices: " + onOff(config.actionBarNotice),
                () -> config.actionBarNotice = !config.actionBarNotice);
        option(() -> "HUD: " + (!config.showHud ? "Off" : config.compactHud ? "Compact" : "Full"), () -> {
            if (!config.showHud) { config.showHud = true; config.compactHud = false; }
            else if (!config.compactHud) config.compactHud = true;
            else config.showHud = false;
        });
        option(() -> "Move HUD", OpenMendClient::openHudEditor);
        option(() -> "Reset defaults", config::resetDefaults);
    }

    private void initSwapping() {
        String server = MendingController.serverKey(Minecraft.getInstance());
        Supplier<OpenMendConfig.Profile> p = () -> config.profile(server);
        option(() -> "Mode: " + title(p.get().mode.name()), () -> {
            OpenMendConfig.SwapMode[] values = OpenMendConfig.SwapMode.values();
            p.get().mode = values[(p.get().mode.ordinal() + 1) % values.length];
        });
        option(() -> "Speed: " + p.get().speedLabel(), () -> p.get().cycleSpeed());
        option(() -> "Min gap: " + p.get().gapMin + " ticks", () -> {
            p.get().gapMin = p.get().gapMin >= p.get().gapMax ? 1 : p.get().gapMin + 1;
        });
        option(() -> "Max gap: " + p.get().gapMax + " ticks", () -> {
            p.get().gapMax = p.get().gapMax >= 20 ? p.get().gapMin : p.get().gapMax + 1;
        });
        option(() -> "Auto-slow: " + onOff(config.autoSlow), () -> config.autoSlow = !config.autoSlow);
        option(() -> String.format(Locale.ROOT, "Re-equip after idle: %.2f s", config.idleTicks / 20.0),
                () -> config.idleTicks = config.idleTicks >= 40 ? 30 : config.idleTicks + 5);
        option(() -> "Resume after attack: " + config.resumeSeconds + " s",
                () -> config.resumeSeconds = config.resumeSeconds >= 30 ? 2 : config.resumeSeconds + 1);
        option(() -> "Visible click delay: " + config.invEquipMinMs + "-" + config.invEquipMaxMs + " ms", () -> {
            int next = config.invEquipMinMs >= 400 ? 40 : config.invEquipMinMs + 40;
            config.setInvEquipRange(next, next + 80);
        });
    }

    /** Adds a button to a two-column grid. */
    private void option(Supplier<String> label, Runnable action) {
        int x = width / 2 - 154 + (cell % 2) * 158;
        int y = 40 + (cell / 2) * 24;
        cell++;
        addRenderableWidget(Button.builder(Component.literal(label.get()), button -> {
            action.run();
            config.save();
            if (Minecraft.getInstance().screen == this) rebuildWidgets();
        }).bounds(x, y, 150, 20).build());
    }

    private String distributionLabel() {
        return switch (config.distribution) {
            case LEVEL -> "Level"; case LOWEST_FIRST -> "Lowest first"; case EVEN -> "Even";
        };
    }

    private static String title(String name) {
        return name.charAt(0) + name.substring(1).toLowerCase(Locale.ROOT);
    }

    private static String onOff(boolean value) { return value ? "On" : "Off"; }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        graphics.drawCenteredString(font, title, width / 2, 16, 0xFFFFFFFF);
        if (swapPage) {
            graphics.drawCenteredString(font, "Server: " + MendingController.serverKey(Minecraft.getInstance()),
                    width / 2, 28, 0xFFAAAAAA);
        }
    }

    @Override
    public void onClose() {
        config.save();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}

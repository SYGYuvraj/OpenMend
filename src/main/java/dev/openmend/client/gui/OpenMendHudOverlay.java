package dev.openmend.client.gui;

import dev.openmend.client.MendMath;
import dev.openmend.client.MendingController;
import dev.openmend.client.OpenMendConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class OpenMendHudOverlay {
    private OpenMendHudOverlay() {}

    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("openmend", "status_hud"),
                (graphics, deltaTracker) -> {
                    Minecraft client = Minecraft.getInstance();
                    OpenMendConfig config = OpenMendConfig.get();
                    if (!config.showHud || client.player == null || client.options.hideGui
                            || client.screen instanceof OpenMendHudEditScreen) return;
                    draw(graphics, client, config, false);
                });
    }

    public static int[] draw(GuiGraphics graphics, Minecraft client, OpenMendConfig config, boolean preview) {
        Player player = client.player;
        String status = config.enabled ? "ON" : "OFF";
        int target = MendingController.activeTarget() > 0 ? MendingController.activeTarget() : config.targetDurability;
        String line1 = "OpenMend  " + status + "  ·  Target " + target;
        String line2 = "State: " + MendingController.stateLabel();
        String line3 = player == null ? "No player" : armorSummary(player);
        String line4 = player == null ? "" : estimateSummary(player, config);
        int maxWidth = Math.max(Math.max(client.font.width(line1), client.font.width(line2)),
                Math.max(client.font.width(line3), client.font.width(line4)));
        int width = maxWidth + 12;
        int height = 8 + 11 * 4 + 2 * 3;
        int x = Math.max(0, Math.min(config.hudX, client.getWindow().getGuiScaledWidth() - width));
        int y = Math.max(0, Math.min(config.hudY, client.getWindow().getGuiScaledHeight() - height));
        int accent = preview ? 0xFF35B9C8 : config.enabled ? 0xFF39B87D : 0xFF77808A;
        graphics.fill(x, y, x + width, y + height, 0xB5101720);
        graphics.fill(x, y, x + 2, y + height, accent);
        graphics.drawString(client.font, Component.literal(line1), x + 7, y + 4, 0xFFFFFFFF, false);
        graphics.drawString(client.font, Component.literal(line2), x + 7, y + 17, 0xFFB7C6D2, false);
        graphics.drawString(client.font, Component.literal(line3), x + 7, y + 30, 0xFFE0E7EC, false);
        graphics.drawString(client.font, Component.literal(line4), x + 7, y + 43, 0xFF8FD6C3, false);
        return new int[]{width, height};
    }

    private static String armorSummary(Player player) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        String[] labels = {"H", "C", "L", "B"};
        StringBuilder result = new StringBuilder("Armor ");
        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = player.getItemBySlot(slots[i]);
            if (i > 0) result.append("  ");
            result.append(labels[i]).append(':');
            if (stack.isEmpty() || !stack.isDamageableItem()) result.append("--");
            else result.append(stack.getMaxDamage() - stack.getDamageValue()).append('/').append(stack.getMaxDamage());
        }
        return result.toString();
    }

    private static String estimateSummary(Player player, OpenMendConfig config) {
        MendMath.Estimate estimate = MendingController.computeMendEstimate(player, config);
        return "XP " + estimate.totalXpNeeded() + "  ·  Bottles " + estimate.bottlesNeeded()
                + "/" + estimate.bottlesInInventory() + "  ·  Reach " + estimate.reachableDurability();
    }
}

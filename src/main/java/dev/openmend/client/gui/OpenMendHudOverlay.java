package dev.openmend.client.gui;

import dev.openmend.client.MendingController;
import dev.openmend.client.OpenMendConfig;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class OpenMendHudOverlay {
    private OpenMendHudOverlay() {}

    public static void register() {
        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath("openmend", "status_hud"),
                (graphics, deltaTracker) -> {
                    Minecraft client = Minecraft.getInstance();
                    OpenMendConfig config = OpenMendConfig.get();
                    if (!config.showHud || client.player == null || client.options.hideGui
                            || client.screen instanceof OpenMendHudEditScreen) return;
                    draw(graphics, client, config);
                });
    }

    public static int[] draw(GuiGraphics graphics, Minecraft client, OpenMendConfig config) {
        List<String> lines = new ArrayList<>();
        lines.add("OpenMend  " + MendingController.statusLabel());
        Player player = client.player;
        if (player != null && !config.compactHud) {
            OpenMendConfig.Profile profile = config.profile(MendingController.serverKey(client));
            String mode = profile.mode.name();
            lines.add(mode.charAt(0) + mode.substring(1).toLowerCase(Locale.ROOT) + ", " + profile.speedLabel());
            lines.add(String.format(Locale.ROOT, "Bottles %d, %.1f XP each",
                    MendingController.bottleCount(player), config.xpPerBottle));
            EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
            String[] names = {"Head", "Chest", "Legs", "Feet"};
            for (int i = 0; i < 4; i++) {
                ItemStack stack = player.getItemBySlot(slots[i]);
                String value = stack.isEmpty() || !stack.isDamageableItem() ? "off"
                        : String.valueOf(stack.getMaxDamage() - stack.getDamageValue());
                int goal = MendingController.goal(i);
                lines.add(names[i] + "  " + value + (goal > 0 ? " / " + goal : ""));
            }
            ItemStack held = player.getMainHandItem();
            ItemStack offhand = player.getOffhandItem();
            if ((held.isDamageableItem() && held.isEnchanted())
                    || (offhand.isDamageableItem() && offhand.isEnchanted())) {
                lines.add("Held item may absorb XP");
            }
        }
        int width = 0;
        for (String line : lines) width = Math.max(width, client.font.width(line));
        width += 10;
        int height = lines.size() * 11 + 7;
        int x = Math.max(0, Math.min(config.hudX, client.getWindow().getGuiScaledWidth() - width));
        int y = Math.max(0, Math.min(config.hudY, client.getWindow().getGuiScaledHeight() - height));
        graphics.fill(x, y, x + width, y + height, 0x90000000);
        for (int i = 0; i < lines.size(); i++) {
            graphics.drawString(client.font, lines.get(i), x + 5, y + 5 + i * 11,
                    i == 0 ? 0xFFFFFFFF : 0xFFC0C0C0, true);
        }
        return new int[]{width, height};
    }
}

package dev.openmend.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.openmend.client.gui.OpenMendConfigScreen;
import dev.openmend.client.gui.OpenMendHudEditScreen;
import dev.openmend.client.gui.OpenMendHudOverlay;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class OpenMendClient implements ClientModInitializer {
    public static final String MOD_ID = "openmend";
    public static KeyMapping TOGGLE_KEY;
    public static KeyMapping SETTINGS_KEY;
    public static KeyMapping PRESET_KEY;
    public static KeyMapping WEAR_ARMOR_KEY;
    public static KeyMapping SPEED_KEY;
    public static KeyMapping.Category CATEGORY;

    @Override
    public void onInitializeClient() {
        OpenMendConfig.get();
        CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
        TOGGLE_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.openmend.toggle", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY));
        SETTINGS_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.openmend.open_gui", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY));
        PRESET_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.openmend.cycle_preset", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY));
        WEAR_ARMOR_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.openmend.wear_armor", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY));

        SPEED_KEY = KeyBindingHelper.registerKeyBinding(new KeyMapping(
                "key.openmend.cycle_speed", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY));

        MendingController.register();
        OpenMendHudOverlay.register();
    }

    public static void openSettings() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new OpenMendConfigScreen(mc.screen));
    }

    public static void openHudEditor() {
        Minecraft mc = Minecraft.getInstance();
        mc.setScreen(new OpenMendHudEditScreen(mc.screen));
    }
}

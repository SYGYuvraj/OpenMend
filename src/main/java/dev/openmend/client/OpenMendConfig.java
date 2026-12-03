package dev.openmend.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.ThreadLocalRandom;

public final class OpenMendConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path PATH = FabricLoader.getInstance().getConfigDir().resolve("openmend.json");
    private static OpenMendConfig instance;

    public boolean enabled = true;
    public Preset preset = Preset.DURA_400;
    public int targetDurability = 400;
    public boolean requireMending = true;
    public boolean onlyOnMend = true;
    public boolean autoReEquip = true;
    public boolean requireHoldingXp = true;
    public boolean combatSafety = true;
    public int invOpenFlashMinMs = 120;
    public int invOpenFlashMaxMs = 200;
    public int invEquipMinMs = 80;
    public int invEquipMaxMs = 160;
    public boolean actionBarNotice = true;
    public boolean autoCapToXp = true;
    public boolean instantSwap = true;
    public boolean showHud = true;
    public int hudX = 8;
    public int hudY = 8;

    public enum Preset {
        DURA_400("Overall 400 Dura", 400),
        DURA_350("350 Dura", 350),
        DURA_250("250 Dura", 250),
        CUSTOM("Custom", -1);

        public final String label;
        public final int threshold;

        Preset(String label, int threshold) {
            this.label = label;
            this.threshold = threshold;
        }
    }

    public static synchronized OpenMendConfig get() {
        if (instance == null) instance = load();
        return instance;
    }

    public void applyPreset(Preset value) {
        if (value == null || value == Preset.CUSTOM) return;
        preset = value;
        targetDurability = value.threshold;
        save();
    }

    public void setCustomDurability(int value) {
        targetDurability = clampStep(value, 50, 590, 10);
        preset = switch (targetDurability) {
            case 400 -> Preset.DURA_400;
            case 350 -> Preset.DURA_350;
            case 250 -> Preset.DURA_250;
            default -> Preset.CUSTOM;
        };
        save();
    }

    public Preset cyclePreset() {
        Preset next = switch (preset) {
            case DURA_400 -> Preset.DURA_350;
            case DURA_350 -> Preset.DURA_250;
            case DURA_250, CUSTOM -> Preset.DURA_400;
        };
        applyPreset(next);
        return next;
    }

    public void setInvOpenFlashRange(int min, int max) {
        int a = clampStep(min, 50, 1000, 10);
        int b = clampStep(max, 50, 1000, 10);
        invOpenFlashMinMs = Math.min(a, b);
        invOpenFlashMaxMs = Math.max(a, b);
        save();
    }

    public void setInvEquipRange(int min, int max) {
        int a = clampStep(min, 20, 1000, 10);
        int b = clampStep(max, 20, 1000, 10);
        invEquipMinMs = Math.min(a, b);
        invEquipMaxMs = Math.max(a, b);
        save();
    }

    public long rollInvOpenFlashMs() {
        return roll(invOpenFlashMinMs, invOpenFlashMaxMs);
    }

    public long rollInvEquipMs() {
        return roll(invEquipMinMs, invEquipMaxMs);
    }

    private static long roll(int min, int max) {
        if (max <= min) return min;
        return ThreadLocalRandom.current().nextLong(min, max + 1L);
    }

    private static int clampStep(int value, int min, int max, int step) {
        int clamped = Math.max(min, Math.min(max, value));
        return Math.round((float) clamped / step) * step;
    }

    public void resetDefaults() {
        enabled = true;
        preset = Preset.DURA_400;
        targetDurability = 400;
        requireMending = true;
        onlyOnMend = true;
        autoReEquip = true;
        requireHoldingXp = true;
        combatSafety = true;
        invOpenFlashMinMs = 120;
        invOpenFlashMaxMs = 200;
        invEquipMinMs = 80;
        invEquipMaxMs = 160;
        actionBarNotice = true;
        autoCapToXp = true;
        instantSwap = true;
        showHud = true;
        hudX = 8;
        hudY = 8;
        save();
    }

    private static OpenMendConfig load() {
        try {
            if (Files.exists(PATH)) {
                try (Reader reader = Files.newBufferedReader(PATH)) {
                    OpenMendConfig loaded = GSON.fromJson(reader, OpenMendConfig.class);
                    if (loaded != null) {
                        loaded.sanitize();
                        return loaded;
                    }
                }
            }
        } catch (Exception exception) {
            System.err.println("[OpenMend] Config read failed; using defaults: " + exception.getMessage());
        }
        OpenMendConfig config = new OpenMendConfig();
        config.save();
        return config;
    }

    public synchronized void save() {
        sanitize();
        try {
            Files.createDirectories(PATH.getParent());
            try (Writer writer = Files.newBufferedWriter(PATH)) {
                GSON.toJson(this, writer);
            }
        } catch (Exception exception) {
            System.err.println("[OpenMend] Config write failed: " + exception.getMessage());
        }
    }

    private void sanitize() {
        if (preset == null) preset = Preset.CUSTOM;
        targetDurability = Math.max(50, Math.min(590, targetDurability));
        invOpenFlashMinMs = clampStep(invOpenFlashMinMs, 50, 1000, 10);
        invOpenFlashMaxMs = clampStep(invOpenFlashMaxMs, 50, 1000, 10);
        if (invOpenFlashMinMs > invOpenFlashMaxMs) {
            int swap = invOpenFlashMinMs; invOpenFlashMinMs = invOpenFlashMaxMs; invOpenFlashMaxMs = swap;
        }
        invEquipMinMs = clampStep(invEquipMinMs, 20, 1000, 10);
        invEquipMaxMs = clampStep(invEquipMaxMs, 20, 1000, 10);
        if (invEquipMinMs > invEquipMaxMs) {
            int swap = invEquipMinMs; invEquipMinMs = invEquipMaxMs; invEquipMaxMs = swap;
        }
        hudX = Math.max(0, Math.min(10000, hudX));
        hudY = Math.max(0, Math.min(10000, hudY));
    }
}

package dev.openmend.client;

import dev.openmend.client.gui.OpenMendConfigScreen;
import dev.openmend.client.gui.SilentInventoryScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.Arrays;
import java.util.Locale;

/**
 * Tick-based controller. Every packet-producing step (open, click, close) goes through
 * {@link #canAct} and at most one happens per client tick.
 */
public final class MendingController {
    private static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final int FIRST_ARMOR_MENU_SLOT = 5;
    private static final int VERIFY_TICKS = 10;

    private enum Mode { READY, SESSION, RESTORING, PAUSED }

    private static Mode mode = Mode.READY;
    private static long tick;
    private static long nextActionTick;
    private static long userActionTick = -1;
    private static long lastThrowTick = -1000;
    private static int idleTicks;
    private static long lastAttackTick = -1000;
    private static int lastHurtTime;
    private static int lastHotbarSlot = -1;
    private static boolean pausedForSpace;
    private static boolean pausedForAttack;
    private static boolean pauseAfterRestore;

    private static final ItemStack[] saved = new ItemStack[4];
    private static final long[] verifyAt = {-1, -1, -1, -1};
    private static final boolean[] expectWorn = new boolean[4];
    private static final int[] retries = new int[4];
    private static final ItemStack[] lastWorn = new ItemStack[4];
    private static int[] goals = new int[4];

    private static SilentInventoryScreen silentScreen;
    private static InventoryScreen visibleScreen;

    private static int sessionThrows;
    private static double sessionXp;
    private static boolean sessionOverflow;

    private MendingController() {}

    public static void register() {
        clearAll();
        ClientTickEvents.END_CLIENT_TICK.register(MendingController::onTick);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            if (world.isClientSide()) {
                userActionTick = tick + 1;
                if (player.getItemInHand(hand).is(Items.EXPERIENCE_BOTTLE)) onThrow(player);
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, world, hand, hit) -> {
            if (world.isClientSide()) userActionTick = tick + 1;
            return InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClientSide()) userActionTick = tick + 1;
            return InteractionResult.PASS;
        });
        AttackEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
            if (world.isClientSide()) userActionTick = tick + 1;
            return InteractionResult.PASS;
        });
        AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
            if (world.isClientSide()) userActionTick = tick + 1;
            return InteractionResult.PASS;
        });
    }

    private static void onThrow(Player player) {
        OpenMendConfig config = OpenMendConfig.get();
        if (!config.enabled) return;
        lastThrowTick = tick;
        idleTicks = 0;
        if (mode == Mode.RESTORING && !pauseAfterRestore) {
            mode = Mode.SESSION;
        } else if (mode == Mode.PAUSED) {
            if (pausedForAttack && tick - lastAttackTick < config.resumeSeconds * 20L) return;
            if (pausedForSpace && !enoughSpaceFor(player, desiredWorn(player, config))) return;
            pausedForAttack = false;
            pausedForSpace = false;
            mode = Mode.SESSION;
        } else if (mode == Mode.READY) {
            mode = Mode.SESSION;
        }
        if (mode == Mode.SESSION) sessionThrows++;
    }

    private static void onTick(Minecraft client) {
        tick++;
        handleKeys(client);
        LocalPlayer player = client.player;
        if (player == null || client.level == null || client.gameMode == null) {
            clearAll();
            return;
        }
        OpenMendConfig config = OpenMendConfig.get();

        int hotbar = player.getInventory().getSelectedSlot();
        if (lastHotbarSlot >= 0 && hotbar != lastHotbarSlot) userActionTick = tick;
        lastHotbarSlot = hotbar;

        boolean newHit = player.hurtTime > lastHurtTime;
        lastHurtTime = player.hurtTime;

        if (!player.isAlive()) {
            clearAll();
            return;
        }
        if (!config.enabled) {
            // Disabling still returns any armor the mod removed.
            if (mode == Mode.SESSION) startRestore(false);
            else if (mode == Mode.RESTORING) pauseAfterRestore = false;
        }

        if (newHit && isAttack(player)) {
            lastAttackTick = tick;
            if (mode != Mode.READY) {
                pausedForAttack = true;
                startRestore(true);
                if (config.actionBarNotice) message(client, "Attacked: putting armor back");
            }
        }

        trackXp(player);

        if (mode == Mode.SESSION) {
            if (silentScreen == null && visibleScreen == null) idleTicks++;
            if (idleTicks >= config.idleTicks) {
                finishSample(config);
                startRestore(false);
            }
        }

        if (client.screen == null || client.screen != silentScreen) silentScreen = null;
        if (client.screen == null || client.screen != visibleScreen) visibleScreen = null;
        if (silentScreen != null && silentScreen.cancelled() && mode == Mode.SESSION) {
            startRestore(true);
        }

        verify(client, player, config);

        if (mode == Mode.SESSION || mode == Mode.RESTORING) {
            step(client, player, config);
        } else if ((silentScreen != null || visibleScreen != null) && canAct()) {
            closeOwned(client, player, config);
        }
    }

    private static void step(Minecraft client, LocalPlayer player, OpenMendConfig config) {
        boolean[] want = mode == Mode.RESTORING ? new boolean[]{true, true, true, true}
                : desiredWorn(player, config);

        if (mode == Mode.SESSION && !enoughSpaceFor(player, want)) {
            pausedForSpace = true;
            startRestore(true);
            message(client, "Paused: not enough inventory space");
            return;
        }

        int index = nextMove(player, want);
        boolean owned = silentScreen != null || visibleScreen != null;
        if (index < 0) {
            if (owned) {
                if (canAct()) closeOwned(client, player, config);
            } else if (mode == Mode.RESTORING && !verifying()) {
                mode = pauseAfterRestore ? Mode.PAUSED : Mode.READY;
                Arrays.fill(saved, ItemStack.EMPTY);
            }
            return;
        }

        if (player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()) return;
        boolean userInventory = client.screen instanceof InventoryScreen && client.screen != visibleScreen;
        if (client.screen != null && !owned && !userInventory) return;
        if (!canAct()) return;

        OpenMendConfig.Profile profile = config.profile(serverKey(client));
        if (!owned && !userInventory && profile.mode != OpenMendConfig.SwapMode.DIRECT) {
            if (profile.mode == OpenMendConfig.SwapMode.SILENT) {
                silentScreen = new SilentInventoryScreen();
                client.setScreen(silentScreen);
            } else {
                visibleScreen = new InventoryScreen(player);
                client.setScreen(visibleScreen);
            }
            schedule(config, profile, true);
            return;
        }

        ItemStack equipped = player.getItemBySlot(SLOTS[index]);
        if (equipped.isEmpty()) {
            int slot = findMatch(player, index, saved[index]);
            if (slot < 0) {
                saved[index] = ItemStack.EMPTY;
                return;
            }
            click(client, player, slot);
            expectWorn[index] = true;
        } else {
            saved[index] = equipped.copy();
            click(client, player, FIRST_ARMOR_MENU_SLOT + index);
            expectWorn[index] = false;
        }
        verifyAt[index] = tick + VERIFY_TICKS;
        schedule(config, profile, false);
    }

    private static boolean canAct() {
        return tick >= nextActionTick && userActionTick != tick;
    }

    private static void schedule(OpenMendConfig config, OpenMendConfig.Profile profile, boolean screenChange) {
        int gap = profile.rollGap();
        if (profile.mode == OpenMendConfig.SwapMode.VISIBLE) {
            long ms = screenChange ? config.rollInvOpenFlashMs() : config.rollInvEquipMs();
            gap = Math.max(gap, (int) Math.ceil(ms / 50.0));
        }
        nextActionTick = tick + Math.max(1, gap);
    }

    private static void click(Minecraft client, Player player, int menuSlot) {
        client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId,
                menuSlot, 0, ClickType.QUICK_MOVE, player);
    }

    private static void closeOwned(Minecraft client, LocalPlayer player, OpenMendConfig config) {
        silentScreen = null;
        visibleScreen = null;
        player.closeContainer();
        schedule(config, config.profile(serverKey(client)), true);
    }

    private static void startRestore(boolean thenPause) {
        if (mode == Mode.PAUSED && !hasSaved()) return;
        mode = Mode.RESTORING;
        pauseAfterRestore = thenPause;
        Arrays.fill(retries, 0);
    }

    private static boolean[] desiredWorn(Player player, OpenMendConfig config) {
        int[] remaining = new int[4];
        int[] max = new int[4];
        boolean[] eligible = new boolean[4];
        boolean[] current = new boolean[4];
        boolean[] want = new boolean[4];
        for (int i = 0; i < 4; i++) {
            ItemStack stack = pieceFor(player, i);
            current[i] = !player.getItemBySlot(SLOTS[i]).isEmpty();
            // Pieces the planner does not manage stay where they are.
            want[i] = current[i];
            if (!isArmor(i, stack) || (config.requireMending && !hasMending(player, stack))) continue;
            eligible[i] = true;
            max[i] = stack.getMaxDamage();
            remaining[i] = max[i] - stack.getDamageValue();
        }
        int bottles = bottleCount(player) + (tick - lastThrowTick < 20 ? 1 : 0);
        double budget = config.autoCapToXp ? bottles * config.xpPerBottle * 2 : Integer.MAX_VALUE;
        goals = SwapPlanner.goals(remaining, max, eligible, config.targetDurability, budget);
        boolean[] planned = SwapPlanner.worn(remaining, goals, eligible, current, config.distribution);
        boolean any = false;
        for (boolean value : planned) any |= value;
        for (int i = 0; i < 4; i++) {
            // With nothing left to mend, everything goes back on.
            if (eligible[i]) want[i] = !any || planned[i];
        }
        return want;
    }

    private static int nextMove(Player player, boolean[] want) {
        // Removals first, so no XP lands on a finished piece.
        for (int i = 0; i < 4; i++) {
            if (verifyAt[i] < 0 && !want[i] && !player.getItemBySlot(SLOTS[i]).isEmpty()) return i;
        }
        for (int i = 0; i < 4; i++) {
            if (verifyAt[i] < 0 && want[i] && player.getItemBySlot(SLOTS[i]).isEmpty()
                    && !saved[i].isEmpty()) return i;
        }
        return -1;
    }

    private static boolean enoughSpaceFor(Player player, boolean[] want) {
        int removals = 0;
        for (int i = 0; i < 4; i++) {
            if (!want[i] && !player.getItemBySlot(SLOTS[i]).isEmpty()) removals++;
        }
        int free = 0;
        for (int slot = 9; slot < 45; slot++) {
            if (player.inventoryMenu.getSlot(slot).getItem().isEmpty()) free++;
        }
        return free >= removals;
    }

    private static void verify(Minecraft client, Player player, OpenMendConfig config) {
        for (int i = 0; i < 4; i++) {
            if (verifyAt[i] < 0 || tick < verifyAt[i]) continue;
            verifyAt[i] = -1;
            boolean worn = !player.getItemBySlot(SLOTS[i]).isEmpty();
            if (worn == expectWorn[i]) {
                retries[i] = 0;
                continue;
            }
            if (config.autoSlow && config.profile(serverKey(client)).stepSlower()) {
                config.save();
                message(client, "Server undid a swap: speed lowered");
            }
            if (++retries[i] > 1) {
                retries[i] = 0;
                message(client, "Swap failed twice: stopped. Check your armor.");
                mode = Mode.PAUSED;
                pausedForAttack = false;
                pausedForSpace = false;
                return;
            }
        }
    }

    private static boolean verifying() {
        for (long value : verifyAt) if (value >= 0) return true;
        return false;
    }

    private static boolean isAttack(Player player) {
        DamageSource source = player.getLastDamageSource();
        return source != null && source.getEntity() != null && source.getEntity() != player;
    }

    private static void trackXp(Player player) {
        for (int i = 0; i < 4; i++) {
            ItemStack now = player.getItemBySlot(SLOTS[i]);
            ItemStack before = lastWorn[i];
            if (mode == Mode.SESSION && !now.isEmpty() && !before.isEmpty() && now.getItem() == before.getItem()) {
                int gain = before.getDamageValue() - now.getDamageValue();
                if (gain > 0) {
                    sessionXp += gain / 2.0;
                    if (now.getDamageValue() == 0) sessionOverflow = true;
                }
            }
            lastWorn[i] = now.copy();
        }
    }

    /** Blends this session's measured XP per bottle into the stored average. */
    private static void finishSample(OpenMendConfig config) {
        if (sessionThrows >= 5 && sessionXp > 0 && !sessionOverflow) {
            double sample = Math.max(3, Math.min(11, sessionXp / sessionThrows));
            double weight = Math.min(1.0, sessionThrows / 20.0);
            config.xpPerBottle += (sample - config.xpPerBottle) * weight;
            config.save();
        }
        sessionThrows = 0;
        sessionXp = 0;
        sessionOverflow = false;
    }

    private static void handleKeys(Minecraft client) {
        OpenMendConfig config = OpenMendConfig.get();
        while (OpenMendClient.TOGGLE_KEY.consumeClick()) {
            config.enabled = !config.enabled;
            config.save();
            pausedForAttack = false;
            pausedForSpace = false;
            if (config.enabled && mode == Mode.PAUSED) mode = Mode.READY;
            message(client, config.enabled ? "Started" : "Stopped");
        }
        while (OpenMendClient.SETTINGS_KEY.consumeClick()) {
            if (client.screen == null) client.setScreen(new OpenMendConfigScreen(null));
        }
        while (OpenMendClient.PRESET_KEY.consumeClick()) {
            message(client, "Durability preset: " + config.cyclePreset().label);
        }
        while (OpenMendClient.SPEED_KEY.consumeClick()) {
            OpenMendConfig.Profile profile = config.profile(serverKey(client));
            profile.cycleSpeed();
            config.save();
            message(client, "Speed: " + profile.speedLabel());
        }
        while (OpenMendClient.WEAR_ARMOR_KEY.consumeClick()) {
            if (client.player != null) wearAll(client.player);
        }
    }

    /** Emergency re-equip: fills empty armor slots with the saved or best matching piece, then pauses. */
    private static void wearAll(Player player) {
        for (int i = 0; i < 4; i++) {
            if (!player.getItemBySlot(SLOTS[i]).isEmpty()) continue;
            if (!saved[i].isEmpty() && findMatch(player, i, saved[i]) >= 0) continue;
            ItemStack best = ItemStack.EMPTY;
            for (int slot = 9; slot < 45; slot++) {
                ItemStack stack = player.inventoryMenu.getSlot(slot).getItem();
                if (isArmor(i, stack) && (best.isEmpty()
                        || stack.getMaxDamage() - stack.getDamageValue()
                        > best.getMaxDamage() - best.getDamageValue())) best = stack;
            }
            saved[i] = best.copy();
        }
        pausedForAttack = false;
        pausedForSpace = false;
        Arrays.fill(verifyAt, -1);
        mode = Mode.RESTORING;
        pauseAfterRestore = true;
    }

    private static ItemStack pieceFor(Player player, int index) {
        ItemStack worn = player.getItemBySlot(SLOTS[index]);
        if (!worn.isEmpty() || saved[index].isEmpty()) return worn;
        int slot = findMatch(player, index, saved[index]);
        return slot < 0 ? ItemStack.EMPTY : player.inventoryMenu.getSlot(slot).getItem();
    }

    private static int findMatch(Player player, int index, ItemStack snapshot) {
        if (snapshot.isEmpty()) return -1;
        int fallback = -1;
        for (int slot = 9; slot < 45; slot++) {
            ItemStack stack = player.inventoryMenu.getSlot(slot).getItem();
            if (!isArmor(index, stack) || stack.getItem() != snapshot.getItem()) continue;
            if (ItemStack.matches(stack, snapshot)) return slot;
            if (fallback < 0) fallback = slot;
        }
        return fallback;
    }

    private static boolean hasMending(Player player, ItemStack stack) {
        try {
            var mending = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.MENDING);
            return EnchantmentHelper.getItemEnchantmentLevel(mending, stack) > 0;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static boolean isArmor(int index, ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return false;
        return switch (index) {
            case 0 -> stack.is(ItemTags.HEAD_ARMOR) || stack.is(Items.CARVED_PUMPKIN);
            case 1 -> stack.is(ItemTags.CHEST_ARMOR) || stack.is(Items.ELYTRA);
            case 2 -> stack.is(ItemTags.LEG_ARMOR);
            case 3 -> stack.is(ItemTags.FOOT_ARMOR);
            default -> false;
        };
    }

    private static boolean hasSaved() {
        for (ItemStack stack : saved) if (!stack.isEmpty()) return true;
        return false;
    }

    private static void clearAll() {
        mode = Mode.READY;
        Arrays.fill(saved, ItemStack.EMPTY);
        Arrays.fill(lastWorn, ItemStack.EMPTY);
        Arrays.fill(verifyAt, -1);
        Arrays.fill(retries, 0);
        goals = new int[4];
        silentScreen = null;
        visibleScreen = null;
        pausedForAttack = false;
        pausedForSpace = false;
        lastAttackTick = -1000;
        lastThrowTick = -1000;
        lastHurtTime = 0;
        lastHotbarSlot = -1;
        idleTicks = 0;
        sessionThrows = 0;
        sessionXp = 0;
        sessionOverflow = false;
    }

    private static void message(Minecraft client, String text) {
        if (client.player != null) client.player.displayClientMessage(Component.literal("OpenMend: " + text), true);
    }

    public static String serverKey(Minecraft client) {
        ServerData server = client.getCurrentServer();
        if (server == null) return "singleplayer";
        String address = server.ip.trim().toLowerCase(Locale.ROOT);
        return address.endsWith(":25565") ? address.substring(0, address.length() - 6) : address;
    }

    public static String statusLabel() {
        OpenMendConfig config = OpenMendConfig.get();
        if (!config.enabled) return "Stopped";
        return switch (mode) {
            case READY -> "Ready";
            case SESSION -> "Mending";
            case RESTORING -> "Re-equipping";
            case PAUSED -> {
                if (pausedForSpace) yield "Paused: inventory full";
                if (pausedForAttack) {
                    long left = config.resumeSeconds * 20L - (tick - lastAttackTick);
                    yield left > 0 ? "Paused: " + (left + 19) / 20 + " s" : "Ready: throw to resume";
                }
                yield "Paused: throw to resume";
            }
        };
    }

    public static int goal(int index) { return goals[index]; }

    public static int bottleCount(Player player) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.EXPERIENCE_BOTTLE)) count += stack.getCount();
        }
        ItemStack offhand = player.getOffhandItem();
        if (offhand.is(Items.EXPERIENCE_BOTTLE)) count += offhand.getCount();
        return count;
    }
}

package dev.openmend.client;

import dev.openmend.client.gui.OpenMendConfigScreen;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.enchantment.Enchantments;

import java.util.Arrays;

public final class MendingController {
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };
    private static final int[] MENU_ARMOR_SLOTS = {5, 6, 7, 8};
    private static final ItemStack[] savedArmor = new ItemStack[4];
    private static final Item[] lastItems = new Item[4];
    private static final int[] lastRemaining = {-1, -1, -1, -1};
    private static final boolean[] pendingUnequip = new boolean[4];
    private static final boolean[] finishedMending = new boolean[4];
    private static final boolean[] sawMendBelowTarget = new boolean[4];

    private enum State {
        IDLE, UNEQUIP_OPEN_WAIT, UNEQUIP_CLICK, UNEQUIP_CLOSE_WAIT,
        RE_EQUIP_OPEN_WAIT, RE_EQUIP_CLICK, RE_EQUIP_CLOSE_WAIT, COOLDOWN
    }

    private static State state = State.IDLE;
    private static long stateDeadlineMs;
    private static boolean openedByMod;
    private static long suppressMendUntilMs;
    private static long lastSelfXpThrowMs;
    private static long lastHurtMs;
    private static long lastXpBottleSeenMs;
    private static int latchedCapTarget = -1;
    private static int activeTarget;

    private MendingController() {}

    public static void register() {
        ClientTickEvents.END_CLIENT_TICK.register(MendingController::onClientTick);
        UseItemCallback.EVENT.register((player, world, hand) -> {
            OpenMendConfig config = OpenMendConfig.get();
            if (!world.isClientSide() || !config.enabled) return InteractionResult.PASS;
            if (player.getItemInHand(hand).is(Items.EXPERIENCE_BOTTLE)) {
                if (shouldBlockXpBottle()) return InteractionResult.FAIL;
                lastSelfXpThrowMs = System.currentTimeMillis();
            }
            return InteractionResult.PASS;
        });
    }

    private static void onClientTick(Minecraft client) {
        OpenMendConfig config = OpenMendConfig.get();
        while (OpenMendClient.TOGGLE_KEY.consumeClick()) {
            config.enabled = !config.enabled;
            config.save();
            resetState(client, true);
            message(client, config.enabled ? "Auto-mend enabled" : "Auto-mend disabled");
        }
        while (OpenMendClient.SETTINGS_KEY.consumeClick()) {
            if (client.screen == null) client.setScreen(new OpenMendConfigScreen(null));
        }
        while (OpenMendClient.PRESET_KEY.consumeClick()) {
            OpenMendConfig.Preset preset = config.cyclePreset();
            Arrays.fill(finishedMending, false);
            Arrays.fill(sawMendBelowTarget, false);
            latchedCapTarget = -1;
            message(client, "Durability preset: " + preset.label);
        }
        while (OpenMendClient.WEAR_ARMOR_KEY.consumeClick()) {
            triggerWearFullArmor(client);
        }

        Player player = client.player;
        if (player == null || client.level == null || client.gameMode == null) {
            resetState(client, false);
            clearTracking();
            return;
        }
        long now = System.currentTimeMillis();
        if (player.hurtTime > 0) lastHurtMs = now;
        if (!config.enabled || !player.isAlive()) {
            resetState(client, true);
            clearTracking();
            return;
        }

        activeTarget = resolveActiveTarget(player, config, now);
        updateArmorTracking(player, config, now);

        switch (state) {
            case IDLE -> handleIdle(client, player, config, now);
            case UNEQUIP_OPEN_WAIT -> {
                if (!(client.screen instanceof InventoryScreen)) { abortToIdle(); break; }
                if (now >= stateDeadlineMs) { state = State.UNEQUIP_CLICK; stateDeadlineMs = 0; }
            }
            case UNEQUIP_CLICK -> handleUnequipClick(client, player, config, now);
            case UNEQUIP_CLOSE_WAIT -> {
                if (!(client.screen instanceof InventoryScreen)) { abortToIdle(); break; }
                if (now >= stateDeadlineMs) {
                    closeModInventory(client);
                    state = State.COOLDOWN;
                    stateDeadlineMs = now + 100;
                }
            }
            case RE_EQUIP_OPEN_WAIT -> {
                if (!(client.screen instanceof InventoryScreen)) { abortToIdle(); break; }
                if (now >= stateDeadlineMs) { state = State.RE_EQUIP_CLICK; stateDeadlineMs = 0; }
            }
            case RE_EQUIP_CLICK -> handleReEquipClick(client, player, config, now);
            case RE_EQUIP_CLOSE_WAIT -> {
                if (!(client.screen instanceof InventoryScreen)) { abortToIdle(); break; }
                if (now >= stateDeadlineMs) {
                    closeModInventory(client);
                    clearSavedArmor();
                    suppressMendUntilMs = now + 200;
                    state = State.COOLDOWN;
                    stateDeadlineMs = now + 150;
                }
            }
            case COOLDOWN -> {
                if (now >= stateDeadlineMs) { state = State.IDLE; stateDeadlineMs = 0; }
            }
        }
    }

    private static void handleIdle(Minecraft client, Player player, OpenMendConfig config, long now) {
        if (!isSafeToMend(player, config, now)) {
            Arrays.fill(pendingUnequip, false);
            return;
        }
        if (config.instantSwap) {
            handleIdleInstant(client, player, config, now);
            return;
        }
        if (config.autoReEquip && hasSavedArmor() && allArmorSlotsEmpty(player)) {
            int[] pair = findFirstReEquipPair(player);
            if (pair != null) {
                openInventoryOrContinue(client, player, State.RE_EQUIP_OPEN_WAIT,
                        State.RE_EQUIP_CLICK, Math.max(40, config.rollInvOpenFlashMs() / 2), now);
                return;
            }
            clearSavedArmor();
        }
        if (nextPendingUnequip() < 0 || !player.inventoryMenu.getCarried().isEmpty()) return;
        openInventoryOrContinue(client, player, State.UNEQUIP_OPEN_WAIT,
                State.UNEQUIP_CLICK, Math.max(40, config.rollInvOpenFlashMs() / 2), now);
    }

    /** Instant mode: armor moves are sent as inventory clicks in the same tick, with no screen opened. */
    private static boolean canSwapWithoutScreen(Minecraft client, Player player) {
        return client.gameMode != null
                && player.containerMenu == player.inventoryMenu
                && player.inventoryMenu.getCarried().isEmpty();
    }

    private static void handleIdleInstant(Minecraft client, Player player, OpenMendConfig config, long now) {
        if (!canSwapWithoutScreen(client, player)) return;
        if (config.autoReEquip && hasSavedArmor() && allArmorSlotsEmpty(player)) {
            if (findFirstReEquipPair(player) != null) {
                reEquipInstant(client, player, config, now);
                return;
            }
            clearSavedArmor();
        }
        if (nextPendingUnequip() >= 0) unequipInstant(client, player, config, now);
    }

    private static void unequipInstant(Minecraft client, Player player, OpenMendConfig config, long now) {
        boolean movedAny = false;
        int index;
        while ((index = nextPendingUnequip()) >= 0) {
            ItemStack equipped = player.getItemBySlot(ARMOR_SLOTS[index]);
            if (!isArmorPiece(index, equipped)) {
                pendingUnequip[index] = false;
                continue;
            }
            if (!hasEmptyInventorySlot(player)) {
                if (config.actionBarNotice) message(client, "Inventory full; armor left equipped");
                state = State.COOLDOWN;
                stateDeadlineMs = now + 500;
                return;
            }
            pendingUnequip[index] = false;
            if (config.autoReEquip) savedArmor[index] = equipped.copy();
            int remaining = equipped.getMaxDamage() - equipped.getDamageValue();
            String itemName = equipped.getHoverName().getString();
            client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId,
                    MENU_ARMOR_SLOTS[index], 0, ClickType.QUICK_MOVE, player);
            finishedMending[index] = true;
            movedAny = true;
            if (config.actionBarNotice) message(client, "Stored " + itemName + " (" + remaining + " durability)");
        }
        if (movedAny) {
            state = State.COOLDOWN;
            stateDeadlineMs = now + 100;
        }
    }

    private static void reEquipInstant(Minecraft client, Player player, OpenMendConfig config, long now) {
        int[] last = null;
        for (int attempt = 0; attempt < ARMOR_SLOTS.length; attempt++) {
            int[] pair = findFirstReEquipPair(player);
            if (pair == null) break;
            if (last != null && last[0] == pair[0] && last[1] == pair[1]) break;
            client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId,
                    pair[1], 0, ClickType.QUICK_MOVE, player);
            last = pair;
        }
        if (findFirstReEquipPair(player) == null) {
            if (config.actionBarNotice) message(client, "Re-equipped mended armor set");
            Arrays.fill(finishedMending, true);
            clearSavedArmor();
            suppressMendUntilMs = now + 200;
            state = State.COOLDOWN;
            stateDeadlineMs = now + 150;
        } else {
            state = State.COOLDOWN;
            stateDeadlineMs = now + 250;
        }
    }

    private static void handleUnequipClick(Minecraft client, Player player, OpenMendConfig config, long now) {
        if (!(client.screen instanceof InventoryScreen)) { abortToIdle(); return; }
        if (now < stateDeadlineMs) return;
        int index = nextPendingUnequip();
        if (index < 0 || !player.inventoryMenu.getCarried().isEmpty()) {
            transitionAfterUnequip(config, now);
            return;
        }
        ItemStack equipped = player.getItemBySlot(ARMOR_SLOTS[index]);
        if (!isArmorPiece(index, equipped)) {
            pendingUnequip[index] = false;
            stateDeadlineMs = now + Math.max(50, config.rollInvEquipMs());
            return;
        }
        if (!hasEmptyInventorySlot(player)) {
            stateDeadlineMs = now + Math.max(250, config.rollInvEquipMs());
            if (config.actionBarNotice) message(client, "Inventory full; armor left equipped");
            return;
        }
        pendingUnequip[index] = false;
        if (config.autoReEquip) savedArmor[index] = equipped.copy();
        int remaining = equipped.getMaxDamage() - equipped.getDamageValue();
        String itemName = equipped.getHoverName().getString();
        client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId,
                MENU_ARMOR_SLOTS[index], 0, ClickType.QUICK_MOVE, player);
        finishedMending[index] = true;
        if (config.actionBarNotice) message(client, "Stored " + itemName + " (" + remaining + " durability)");
        if (nextPendingUnequip() >= 0 && player.inventoryMenu.getCarried().isEmpty()) {
            stateDeadlineMs = now + Math.max(50, config.rollInvEquipMs());
        } else {
            transitionAfterUnequip(config, now);
        }
    }

    private static void transitionAfterUnequip(OpenMendConfig config, long now) {
        if (openedByMod) {
            state = State.UNEQUIP_CLOSE_WAIT;
            stateDeadlineMs = now + Math.max(40, config.rollInvOpenFlashMs());
        } else {
            state = State.COOLDOWN;
            stateDeadlineMs = now + 100;
        }
    }

    private static void handleReEquipClick(Minecraft client, Player player, OpenMendConfig config, long now) {
        if (!(client.screen instanceof InventoryScreen)) { abortToIdle(); return; }
        if (now < stateDeadlineMs) return;
        int[] pair = findFirstReEquipPair(player);
        if (pair == null) {
            if (config.actionBarNotice) message(client, "Re-equipped mended armor set");
            Arrays.fill(finishedMending, true);
            if (openedByMod) {
                state = State.RE_EQUIP_CLOSE_WAIT;
                stateDeadlineMs = now + Math.max(40, config.rollInvOpenFlashMs() / 2);
            } else {
                clearSavedArmor();
                suppressMendUntilMs = now + 200;
                state = State.COOLDOWN;
                stateDeadlineMs = now + 150;
            }
            return;
        }
        int armorIndex = pair[0];
        int inventoryMenuSlot = pair[1];
        client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId,
                inventoryMenuSlot, 0, ClickType.QUICK_MOVE, player);
        int[] next = findFirstReEquipPair(player);
        if (next != null) {
            stateDeadlineMs = now + Math.max(20, config.rollInvEquipMs());
        }
    }

    private static void openInventoryOrContinue(Minecraft client, Player player, State openWait,
                                                 State clickState, long delay, long now) {
        if (client.screen == null) {
            client.setScreen(new InventoryScreen(player));
            openedByMod = true;
            state = openWait;
            stateDeadlineMs = now + delay;
        } else if (client.screen instanceof InventoryScreen) {
            openedByMod = false;
            state = clickState;
            stateDeadlineMs = 0;
        }
    }

    private static void closeModInventory(Minecraft client) {
        if (openedByMod && client.screen instanceof InventoryScreen) client.setScreen(null);
        openedByMod = false;
    }

    private static void updateArmorTracking(Player player, OpenMendConfig config, long now) {
        Holder<Enchantment> mending = null;
        if (config.requireMending) {
            try {
                mending = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.MENDING);
            } catch (RuntimeException ignored) {
                // If the registry lookup fails, no item is assumed to have Mending.
            }
        }
        boolean suppress = now < suppressMendUntilMs || !isSafeToMend(player, config, now);
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = player.getItemBySlot(ARMOR_SLOTS[i]);
            if (!isArmorPiece(i, stack)) {
                lastItems[i] = null;
                lastRemaining[i] = -1;
                pendingUnequip[i] = false;
                sawMendBelowTarget[i] = false;
                continue;
            }
            int remaining = stack.getMaxDamage() - stack.getDamageValue();
            Item item = stack.getItem();
            boolean changed = lastItems[i] != item || lastRemaining[i] < 0;
            int previous = lastRemaining[i];
            lastItems[i] = item;
            lastRemaining[i] = remaining;

            boolean hasMending = !config.requireMending || (mending != null
                    && EnchantmentHelper.getItemEnchantmentLevel(mending, stack) > 0);
            if (!hasMending) {
                pendingUnequip[i] = false;
                sawMendBelowTarget[i] = false;
                continue;
            }
            int itemTarget = Math.min(activeTarget, stack.getMaxDamage());
            // EzMend lowers the stop threshold briefly after an XP-bottle throw.
            // This small buffer accounts for the XP orb's travel/repair timing.
            if (now - lastSelfXpThrowMs <= 800 && itemTarget > 60) {
                itemTarget = Math.max(1, itemTarget - 14);
            }
            if (remaining < itemTarget) {
                finishedMending[i] = false;
                sawMendBelowTarget[i] = true;
                pendingUnequip[i] = false;
                continue;
            }
            if (finishedMending[i] || changed) {
                finishedMending[i] = true;
                sawMendBelowTarget[i] = false;
                pendingUnequip[i] = false;
                continue;
            }
            if (remaining > previous) sawMendBelowTarget[i] = true;
            if (suppress) {
                pendingUnequip[i] = false;
                continue;
            }
            if (!config.onlyOnMend || sawMendBelowTarget[i]) pendingUnequip[i] = true;
        }
    }

    private static boolean isSafeToMend(Player player, OpenMendConfig config, long now) {
        if (config.combatSafety && (player.hurtTime > 0 || now - lastHurtMs <= 2000)) return false;
        if (config.requireHoldingXp) {
            boolean holdingXp = player.getMainHandItem().is(Items.EXPERIENCE_BOTTLE)
                    || player.getOffhandItem().is(Items.EXPERIENCE_BOTTLE);
            boolean justThrew = now - lastSelfXpThrowMs <= 2500;
            if (!holdingXp && !justThrew) return false;
        }
        return true;
    }

    private static int resolveActiveTarget(Player player, OpenMendConfig config, long now) {
        if (!config.autoCapToXp) {
            latchedCapTarget = -1;
            return config.targetDurability;
        }
        MendMath.Estimate estimate = computeMendEstimate(player, config);
        if (estimate.bottlesInInventory() > 0) {
            latchedCapTarget = estimate.reachableDurability();
            lastXpBottleSeenMs = now;
            return latchedCapTarget;
        }
        if (latchedCapTarget > 0 && now - lastXpBottleSeenMs <= 3000) return latchedCapTarget;
        latchedCapTarget = -1;
        return config.targetDurability;
    }

    public static MendMath.Estimate computeMendEstimate(Player player, OpenMendConfig config) {
        int[] remaining = new int[4];
        int[] maximum = new int[4];
        boolean[] eligible = new boolean[4];
        Holder<Enchantment> mending = null;
        if (config.requireMending) {
            try {
                mending = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.MENDING);
            } catch (RuntimeException ignored) {}
        }
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            ItemStack stack = player.getItemBySlot(ARMOR_SLOTS[i]);
            if (!isArmorPiece(i, stack)) continue;
            if (config.requireMending && (mending == null
                    || EnchantmentHelper.getItemEnchantmentLevel(mending, stack) <= 0)) continue;
            maximum[i] = stack.getMaxDamage();
            remaining[i] = maximum[i] - stack.getDamageValue();
            eligible[i] = true;
        }
        return MendMath.estimate(remaining, maximum, eligible, config.targetDurability, countExperienceBottles(player));
    }

    private static int countExperienceBottles(Player player) {
        int count = 0;
        for (int i = 0; i < 36; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(Items.EXPERIENCE_BOTTLE)) count += stack.getCount();
        }
        return count;
    }

    private static boolean isArmorPiece(int index, ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageableItem()) return false;
        return switch (index) {
            case 0 -> stack.is(ItemTags.HEAD_ARMOR) || stack.is(Items.CARVED_PUMPKIN);
            case 1 -> stack.is(ItemTags.CHEST_ARMOR);
            case 2 -> stack.is(ItemTags.LEG_ARMOR);
            case 3 -> stack.is(ItemTags.FOOT_ARMOR);
            default -> false;
        };
    }

    private static boolean hasEmptyInventorySlot(Player player) {
        for (int menuSlot = 9; menuSlot < 45; menuSlot++) {
            if (player.inventoryMenu.getSlot(menuSlot).getItem().isEmpty()) return true;
        }
        return false;
    }

    private static int nextPendingUnequip() {
        for (int i = 0; i < pendingUnequip.length; i++) if (pendingUnequip[i]) return i;
        return -1;
    }

    private static boolean allArmorSlotsEmpty(Player player) {
        for (EquipmentSlot slot : ARMOR_SLOTS) if (!player.getItemBySlot(slot).isEmpty()) return false;
        return true;
    }

    private static boolean hasSavedArmor() {
        for (ItemStack stack : savedArmor) if (stack != null && !stack.isEmpty()) return true;
        return false;
    }

    private static int[] findFirstReEquipPair(Player player) {
        for (int armorIndex = 0; armorIndex < savedArmor.length; armorIndex++) {
            ItemStack snapshot = savedArmor[armorIndex];
            if (snapshot == null || snapshot.isEmpty()) continue;
            if (!player.getItemBySlot(ARMOR_SLOTS[armorIndex]).isEmpty()) {
                savedArmor[armorIndex] = ItemStack.EMPTY;
                continue;
            }
            int exactMatch = -1;
            int sameItemFallback = -1;
            for (int menuSlot = 9; menuSlot < 45; menuSlot++) {
                ItemStack candidate = player.inventoryMenu.getSlot(menuSlot).getItem();
                if (!isArmorPiece(armorIndex, candidate)) continue;
                if (candidate.getItem() != snapshot.getItem()) continue;
                if (ItemStack.matches(candidate, snapshot)) {
                    exactMatch = menuSlot;
                    break;
                }
                if (sameItemFallback < 0) sameItemFallback = menuSlot;
            }
            if (exactMatch >= 0) return new int[]{armorIndex, exactMatch};
            if (sameItemFallback >= 0) return new int[]{armorIndex, sameItemFallback};
            savedArmor[armorIndex] = ItemStack.EMPTY;
        }
        return null;
    }

    private static int findBestInventoryArmorSlot(Player player, int armorIndex,
                                                   Holder<Enchantment> mending) {
        int bestSlot = -1;
        int bestScore = Integer.MIN_VALUE;
        for (int menuSlot = 9; menuSlot < 45; menuSlot++) {
            ItemStack candidate = player.inventoryMenu.getSlot(menuSlot).getItem();
            if (!isArmorPiece(armorIndex, candidate)) continue;
            int score = candidate.getMaxDamage() - candidate.getDamageValue();
            if (mending != null && EnchantmentHelper.getItemEnchantmentLevel(mending, candidate) > 0) {
                score += 100_000;
            }
            if (score > bestScore) {
                bestScore = score;
                bestSlot = menuSlot;
            }
        }
        return bestSlot;
    }

    private static void triggerWearFullArmor(Minecraft client) {
        Player player = client.player;
        if (player == null || client.gameMode == null || client.level == null) return;
        if (client.screen != null && !(client.screen instanceof InventoryScreen)) return;
        if (state != State.IDLE && state != State.COOLDOWN) return;
        if (!player.inventoryMenu.getCarried().isEmpty()) {
            message(client, "Place the held item before equipping armor");
            return;
        }

        Holder<Enchantment> mending = null;
        try {
            mending = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.MENDING);
        } catch (RuntimeException ignored) {
            // Armor selection still works when the enchantment registry is unavailable.
        }

        boolean selectedAny = false;
        for (int i = 0; i < ARMOR_SLOTS.length; i++) {
            if (!player.getItemBySlot(ARMOR_SLOTS[i]).isEmpty()) continue;
            if (savedArmor[i] != null && !savedArmor[i].isEmpty()
                    && findInventoryMatch(player, i, savedArmor[i]) >= 0) {
                selectedAny = true;
                continue;
            }
            int selected = findBestInventoryArmorSlot(player, i, mending);
            if (selected >= 0) {
                savedArmor[i] = player.inventoryMenu.getSlot(selected).getItem().copy();
                selectedAny = true;
            }
        }

        if (!selectedAny || findFirstReEquipPair(player) == null) {
            if (!hasSavedArmor()) message(client, "No missing armor found in inventory");
            else message(client, "No matching armor found in inventory");
            return;
        }
        long now = System.currentTimeMillis();
        OpenMendConfig config = OpenMendConfig.get();
        if (config.instantSwap) {
            if (player.containerMenu == player.inventoryMenu) {
                reEquipInstant(client, player, config, now);
            } else {
                message(client, "Close the open container first");
            }
            return;
        }
        openInventoryOrContinue(client, player, State.RE_EQUIP_OPEN_WAIT,
                State.RE_EQUIP_CLICK, Math.max(40, config.rollInvOpenFlashMs() / 2), now);
    }

    private static int findInventoryMatch(Player player, int armorIndex, ItemStack snapshot) {
        int fallback = -1;
        for (int menuSlot = 9; menuSlot < 45; menuSlot++) {
            ItemStack candidate = player.inventoryMenu.getSlot(menuSlot).getItem();
            if (!isArmorPiece(armorIndex, candidate) || candidate.getItem() != snapshot.getItem()) continue;
            if (ItemStack.matches(candidate, snapshot)) return menuSlot;
            if (fallback < 0) fallback = menuSlot;
        }
        return fallback;
    }

    private static boolean shouldBlockXpBottle() {
        return nextPendingUnequip() >= 0 || (state != State.IDLE && state != State.COOLDOWN);
    }

    private static void abortToIdle() {
        openedByMod = false;
        state = State.IDLE;
        stateDeadlineMs = 0;
    }

    private static void resetState(Minecraft client, boolean closeOwnedScreen) {
        if (closeOwnedScreen && openedByMod && client.screen instanceof InventoryScreen) client.setScreen(null);
        openedByMod = false;
        state = State.IDLE;
        stateDeadlineMs = 0;
    }

    private static void clearSavedArmor() {
        Arrays.fill(savedArmor, ItemStack.EMPTY);
    }

    private static void clearTracking() {
        Arrays.fill(lastItems, null);
        Arrays.fill(lastRemaining, -1);
        Arrays.fill(pendingUnequip, false);
        Arrays.fill(finishedMending, false);
        Arrays.fill(sawMendBelowTarget, false);
        clearSavedArmor();
        suppressMendUntilMs = 0;
        latchedCapTarget = -1;
        lastXpBottleSeenMs = 0;
        lastSelfXpThrowMs = 0;
        lastHurtMs = 0;
    }

    private static void message(Minecraft client, String message) {
        if (client.player != null) {
            client.player.displayClientMessage(Component.literal("[OpenMend] " + message), true);
        }
    }

    public static int activeTarget() { return activeTarget; }
    public static String stateLabel() { return state.name().replace('_', ' '); }
    public static int bottleCount(Player player) { return countExperienceBottles(player); }
}

package dev.openmend.client;

/** Pure XP/durability calculations shared by the HUD and controller. */
public final class MendMath {
    private MendMath() {}

    public record Estimate(int totalXpNeeded, int bottlesNeeded, int bottlesInInventory, int reachableDurability) {}

    public static Estimate estimate(int[] remaining, int[] maxDurability, boolean[] eligible,
                                    int requestedTarget, int bottlesInInventory) {
        if (remaining == null || maxDurability == null || eligible == null
                || remaining.length != maxDurability.length || remaining.length != eligible.length) {
            throw new IllegalArgumentException("Durability arrays must be non-null and equal length");
        }
        int target = Math.max(1, requestedTarget);
        int totalXp = xpNeeded(remaining, maxDurability, eligible, target);
        int bottlesNeeded = (totalXp + 6) / 7;
        int availableBottles = Math.max(0, bottlesInInventory);
        int reachable = target;
        if (availableBottles < bottlesNeeded) {
            int low = 0;
            int high = target;
            int budgetDurability = availableBottles * 14;
            while (low < high) {
                int mid = (low + high + 1) >>> 1;
                if (durabilityNeeded(remaining, maxDurability, eligible, mid) <= budgetDurability) {
                    low = mid;
                } else {
                    high = mid - 1;
                }
            }
            reachable = low;
        }
        return new Estimate(totalXp, bottlesNeeded, availableBottles, reachable);
    }

    private static int xpNeeded(int[] remaining, int[] maxDurability, boolean[] eligible, int target) {
        int xp = 0;
        for (int i = 0; i < remaining.length; i++) {
            if (!eligible[i]) continue;
            int desired = Math.min(target, Math.max(0, maxDurability[i]));
            int deficit = Math.max(0, desired - Math.max(0, remaining[i]));
            xp += (deficit + 1) / 2;
        }
        return xp;
    }

    private static int durabilityNeeded(int[] remaining, int[] maxDurability, boolean[] eligible, int target) {
        int needed = 0;
        for (int i = 0; i < remaining.length; i++) {
            if (!eligible[i]) continue;
            int desired = Math.min(target, Math.max(0, maxDurability[i]));
            needed += Math.max(0, desired - Math.max(0, remaining[i]));
        }
        return needed;
    }
}

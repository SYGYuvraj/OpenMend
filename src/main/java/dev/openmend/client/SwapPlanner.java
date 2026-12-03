package dev.openmend.client;

/** Pure planning math: which Mending pieces should be worn while XP arrives. */
public final class SwapPlanner {
    /** Durability one orb can overshoot by. */
    public static final int MARGIN = 14;
    /** Pieces this close to the lowest one are mended together. */
    public static final int BAND = 28;

    public enum Distribution { LEVEL, LOWEST_FIRST, EVEN }

    private SwapPlanner() {}

    /** Final durability goal per piece: equal final durability, lowest raised first. */
    public static int[] goals(int[] remaining, int[] max, boolean[] eligible, int target, double budget) {
        int low = 0;
        int high = Math.max(0, target);
        while (low < high) {
            int mid = (low + high + 1) >>> 1;
            long need = 0;
            for (int i = 0; i < remaining.length; i++) {
                if (eligible[i]) need += Math.max(0, Math.min(mid, max[i]) - remaining[i]);
            }
            if (need <= budget) low = mid; else high = mid - 1;
        }
        int[] goals = new int[remaining.length];
        for (int i = 0; i < remaining.length; i++) {
            if (eligible[i]) goals[i] = Math.max(remaining[i], Math.min(low, max[i]));
        }
        return goals;
    }

    /** Returns which eligible pieces should be worn. All false means nothing is left to mend. */
    public static boolean[] worn(int[] remaining, int[] goals, boolean[] eligible, boolean[] current,
                                 Distribution mode) {
        boolean[] open = new boolean[remaining.length];
        int lowest = -1;
        for (int i = 0; i < remaining.length; i++) {
            // A removed piece needs a larger gap before it returns, to avoid flip-flopping.
            int margin = current[i] ? MARGIN : MARGIN * 2;
            open[i] = eligible[i] && goals[i] - remaining[i] > margin;
            if (open[i] && (lowest < 0 || remaining[i] < remaining[lowest])) lowest = i;
        }
        if (lowest < 0 || mode == Distribution.EVEN) return open;
        boolean[] result = new boolean[remaining.length];
        if (mode == Distribution.LOWEST_FIRST) {
            int chosen = lowest;
            for (int i = 0; i < remaining.length; i++) {
                if (open[i] && current[i] && remaining[i] <= remaining[lowest] + BAND) { chosen = i; break; }
            }
            result[chosen] = true;
            return result;
        }
        for (int i = 0; i < remaining.length; i++) {
            int band = current[i] ? BAND : BAND / 2;
            result[i] = open[i] && remaining[i] <= remaining[lowest] + band;
        }
        return result;
    }
}

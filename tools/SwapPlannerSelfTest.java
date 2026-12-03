import dev.openmend.client.SwapPlanner;
import dev.openmend.client.SwapPlanner.Distribution;
import java.util.Arrays;

public final class SwapPlannerSelfTest {
    private static void expect(String label, String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError(label + ": expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        int[] rem = {100, 300, 200, 390};
        int[] max = {407, 592, 555, 481};
        boolean[] all = {true, true, true, true};
        expect("ample XP", "[400, 400, 400, 400]",
                Arrays.toString(SwapPlanner.goals(rem, max, all, 400, 100000)));
        expect("limited XP levels lowest first", "[250, 300, 250, 390]",
                Arrays.toString(SwapPlanner.goals(rem, max, all, 400, 200)));
        expect("no XP", "[100, 300, 200, 390]",
                Arrays.toString(SwapPlanner.goals(rem, max, all, 400, 0)));
        int[] goals = {400, 400, 400, 400};
        expect("level", "[true, false, false, false]",
                Arrays.toString(SwapPlanner.worn(rem, goals, all, all, Distribution.LEVEL)));
        expect("lowest first", "[true, false, false, false]",
                Arrays.toString(SwapPlanner.worn(rem, goals, all, all, Distribution.LOWEST_FIRST)));
        expect("even skips nearly done", "[true, true, true, false]",
                Arrays.toString(SwapPlanner.worn(rem, goals, all, all, Distribution.EVEN)));
        expect("nothing left", "[false, false, false, false]",
                Arrays.toString(SwapPlanner.worn(goals, goals, all, all, Distribution.LEVEL)));
        System.out.println("SwapPlannerSelfTest: 7 checks passed");
    }
}

import dev.openmend.client.MendMath;

public final class MendMathSelfTest {
    private static void expect(String label, int expected, int actual) {
        if (expected != actual) {
            throw new AssertionError(label + ": expected " + expected + ", got " + actual);
        }
    }

    public static void main(String[] args) {
        MendMath.Estimate enough = MendMath.estimate(
                new int[]{100}, new int[]{500}, new boolean[]{true}, 400, 100);
        expect("XP needed", 150, enough.totalXpNeeded());
        expect("bottles needed", 22, enough.bottlesNeeded());
        expect("reachable with ample bottles", 400, enough.reachableDurability());

        MendMath.Estimate limited = MendMath.estimate(
                new int[]{100}, new int[]{500}, new boolean[]{true}, 400, 10);
        expect("limited-bottle reach", 240, limited.reachableDurability());

        MendMath.Estimate twoPieces = MendMath.estimate(
                new int[]{390, 350}, new int[]{500, 450}, new boolean[]{true, true}, 400, 10);
        expect("two-piece XP", 30, twoPieces.totalXpNeeded());
        expect("two-piece bottles", 5, twoPieces.bottlesNeeded());

        MendMath.Estimate none = MendMath.estimate(
                new int[]{0}, new int[]{500}, new boolean[]{false}, 400, 0);
        expect("no eligible XP", 0, none.totalXpNeeded());
        expect("no eligible reach", 400, none.reachableDurability());

        MendMath.Estimate emptyInventory = MendMath.estimate(
                new int[]{100}, new int[]{500}, new boolean[]{true}, 400, 0);
        expect("zero-bottle reach", 100, emptyInventory.reachableDurability());

        System.out.println("MendMathSelfTest: 5 scenarios passed");
    }
}

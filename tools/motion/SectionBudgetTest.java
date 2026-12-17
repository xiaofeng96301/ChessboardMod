package com.chessboard.client.renderer;

public final class SectionBudgetTest {
    static void check(boolean value) { if (!value) throw new AssertionError(); }
    public static void main(String[] args) {
        int boards = 224, fullBoard = 32 * (64 + 9);
        check((long)boards * fullBoard * 128 > 32 * 1024 * 1024);
        var section = new SectionBudget();
        int drawn = 0;
        for (int i=0; i<boards; i++) if (section.reserve(fullBoard)) drawn++;
        check(drawn == SectionBudget.LIMIT / fullBoard);
        int left = SectionBudget.LIMIT - drawn * fullBoard;
        check(!section.reserve(Long.MAX_VALUE));
        check(!section.reserve(-1));
        check(section.reserve(left) && !section.reserve(1));
        var mixed = new SectionBudget();
        long used = 0;
        for (int i=0; i<256; i++) {
            check(mixed.reserve(32));
            used += 32;
        }
        for (int i=0; i<256; i++) {
            int cost = switch(i%4) {
                case 0 -> 225 * GomokuMesh.FACES.size();
                case 1 -> fullBoard;
                case 2 -> 2738;
                default -> 19;
            };
            boolean fits = mixed.reserve(cost);
            check(fits == (used + cost <= SectionBudget.LIMIT));
            if (fits) used += cost;
        }
        check(used * 128 <= 22 * 1024 * 1024);
        System.out.println("PASS unified section: " + drawn + "/224 full boards; mixed, skins, atomic rejection, overflow");
    }
}

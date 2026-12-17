import com.chessboard.api.skin.SkinSlots;

/** 单独启动 JVM 测试；每种注册顺序均应产生相同的名称、下标和存档键。 */
public final class SkinSlotsTest {
    private static final String[] OLD = {
        "board", "chinese", "chess_white", "chess_black", "gomoku_black", "gomoku_white",
        "gomoku_gray", "flight_red", "flight_yellow", "flight_blue", "flight_green",
        "tablut_swede", "tablut_muscovite"
    };
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    private static void expect(Class<? extends RuntimeException> error, Runnable operation) {
        try { operation.run(); }
        catch (RuntimeException e) { if (error.isInstance(e)) return; throw e; }
        throw new AssertionError("Missing " + error.getName());
    }
    private static void legacy() {
        check(SkinSlots.LEGACY_COUNT == OLD.length, "legacy count");
        for (int i = 0; i < OLD.length; i++) {
            String id = "chessboard:" + OLD[i];
            check(SkinSlots.id(i).equals(id) && SkinSlots.index(id) == i, id);
            check(SkinSlots.key(i).equals("skin" + i), "legacy key " + i);
        }
    }
    public static void main(String[] args) {
        legacy();
        check(!SkinSlots.frozen() && SkinSlots.count() == 13, "startup");
        expect(IllegalArgumentException.class, () -> SkinSlots.register("chessboard:board", "duplicate"));
        expect(IllegalArgumentException.class, () -> SkinSlots.register("bad id", "one"));
        expect(IllegalArgumentException.class, () -> SkinSlots.register("test:one", " "));
        for (String id : args) SkinSlots.register(id, id);
        expect(IllegalArgumentException.class, () -> SkinSlots.register("test:one", "duplicate"));
        check(SkinSlots.index("test:one") == -1 && SkinSlots.count() == 13, "unpublished extension");
        SkinSlots.freeze();
        SkinSlots.freeze();
        legacy();
        check(SkinSlots.frozen() && SkinSlots.count() == 13 + args.length, "frozen count");
        java.util.Arrays.sort(args);
        for (int i = 0; i < args.length; i++) {
            int slot = 13 + i;
            check(SkinSlots.index(args[i]) == slot && SkinSlots.id(slot).equals(args[i]), "order");
            check(SkinSlots.key(slot).equals("skin:" + args[i]), "stable extension key");
            check(SkinSlots.label(slot).equals(args[i]), "label");
        }
        check(SkinSlots.index("absent:slot") == -1 && SkinSlots.index(null) == -1, "unknown");
        expect(IllegalStateException.class, () -> SkinSlots.register("test:late", "late"));
        System.out.println("PASS legacy + extension slots: " + String.join(",", args));
    }
}

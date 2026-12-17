import com.chessboard.api.event.BoardEvent;
import com.chessboard.api.event.BoardEvents;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/** Run directly with the JDK, without Minecraft. */
public final class BoardEventsTest {
    private static final BoardEvent.Source SOURCE = new BoardEvent.Source(
            "minecraft:overworld", -10, 70, 43, "chessboard:flight_chess_board");

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    public static void main(String[] args) {
        int[] before = {1, 0, 2, 0};
        int[] after = {0, 0, 1, 2};
        var events = new ArrayList<BoardEvent>();
        var handle = BoardEvents.subscribe(events::add);
        BoardEvents.post(SOURCE, BoardEvent.Kind.MOVE, before, after, 0, 2, 1, "");
        BoardEvents.post(SOURCE, BoardEvent.Kind.CAPTURE, before, after, 0, 2, 0, "");
        before[0] = 77;
        after[2] = 88;
        var move = events.getFirst();
        check(move.source().equals(SOURCE) && move.fromCell() == 0 && move.toCell() == 2 && move.value() == 1,
                "Source and action metadata");
        check(events.get(1).kind() == BoardEvent.Kind.CAPTURE && move.changes().equals(List.of(
                new BoardEvent.CellChange(0, 1, 0), new BoardEvent.CellChange(2, 2, 1),
                new BoardEvent.CellChange(3, 0, 2))), "Capture and return-home diff");
        try {
            move.changes().clear();
            throw new AssertionError("Mutable diff");
        } catch (UnsupportedOperationException expected) { /* immutable */ }
        var input = new ArrayList<>(move.changes());
        var copy = new BoardEvent(SOURCE, move.kind(), input, 0, 2, 1, null);
        input.clear();
        check(copy.equals(move), "Defensive copy and default mode");
        for (int i = 0; i < 2; i++) BoardEvents.post(SOURCE, BoardEvent.Kind.ROLL, after, after, -1, 1, 4, "");
        check(events.size() == 4 && events.get(2).changes().isEmpty() && events.get(2).equals(events.get(3)),
                "Same-face rolls must not disappear");
        for (var kind : List.of(BoardEvent.Kind.PLACE, BoardEvent.Kind.FLIP, BoardEvent.Kind.UNDO,
                BoardEvent.Kind.RESET, BoardEvent.Kind.START, BoardEvent.Kind.IMPORT)) {
            BoardEvents.post(SOURCE, kind, before, after, -1, -1, 0, "example");
            check(events.getLast().kind() == kind && events.getLast().mode().equals("example"), "Kind: " + kind);
        }
        handle.close();
        check(!BoardEvents.hasListeners(), "Unsubscribe");

        var calls = new ArrayList<String>();
        Consumer<BoardEvent> same = e -> calls.add("same");
        var first = BoardEvents.subscribe(same);
        var second = BoardEvents.subscribe(same);
        first.close();
        first.close();
        var remover = BoardEvents.subscribe(e -> { calls.add("remove"); second.close(); });
        var broken = BoardEvents.subscribe(e -> { throw new IllegalStateException("expected test exception"); });
        var last = BoardEvents.subscribe(e -> calls.add("last"));
        BoardEvents.post(move);
        broken.close();
        BoardEvents.post(move);
        check(calls.equals(List.of("same", "remove", "last", "remove", "last")), "Order and exception isolation");
        remover.close();
        last.close();
        check(!BoardEvents.hasListeners(), "No leaked subscribers");
        System.out.println("PASS BoardEvents: 9 types, snapshots, repeated rolls, subscriptions, exception isolation");
    }
}

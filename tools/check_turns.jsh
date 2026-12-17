// jshell --class-path build/classes/java/main -q tools/check_turns.jsh
import com.chessboard.game.*;
import com.chessboard.api.BoardGameLogic.ClickResult;
import java.util.*;

void check(boolean ok, String label) {
    if (!ok) throw new AssertionError(label);
}

void place(PlaceGameLogic g, int[] board, int cell, int expected, String label) {
    var result = g.onClick(board, -1, -1, cell / g.cols(), cell % g.cols());
    check(result instanceof ClickResult.Place && board[cell] == expected, g.codePrefix() + ": " + label);
}

// 模拟方块实体：先按差量恢复旧值，再通知规则层。
void undo(PlaceGameLogic g, int[] board, int[] record) {
    for (int k = 1; k < record.length; k += 2) board[record[k]] = record[k + 1];
    g.onUndo();
}

void turns(PlaceGameLogic g) {
    int[] a = new int[g.rows() * g.cols()], b = a.clone();
    g.initBoard(a);
    g.initBoard(b);
    place(g, a, 0, 1, "A 先手");
    place(g, b, 0, 1, "B 独立先手");
    String odd = g.encodePieces(a);
    for (String suffix : List.of("1", "?00", "1ZZ")) {
        check(!g.decodePieces(a, odd + suffix) && odd.equals(g.encodePieces(a)), "无效导入保持原盘");
    }
    g.initBoard(b);
    check(g.onClick(a, -1, -1, 0, 0) instanceof ClickResult.None, "重复落子应无效");
    place(g, a, 1, 2, "重置 B 不影响 A");
    String even = g.encodePieces(a);
    check(g.decodePieces(b, odd), "奇数局面导入");
    place(g, b, 1, 2, "导入后轮到后手");
    undo(g, a, new int[]{1, 1, 0});
    place(g, b, 2, 1, "A 悔棋不影响 B");
    place(g, a, 2, 2, "撤销后重下后手");
    check(g.decodePieces(b, even), "偶数局面导入");
    place(g, b, 2, 1, "导入后轮到先手");
}

void grayTurns() {
    var g = GomokuLogic.INSTANCE;
    int[] board = new int[g.rows() * g.cols()];
    var history = new ArrayDeque<int[]>();
    g.startBoard(board, "randomstart", history::push);
    check(history.size() >= 3 && history.size() <= 10, "随机灰棋数量");
    while (!history.isEmpty()) {
        int[] record = history.pop();
        check(board[record[1]] == GomokuLogic.GRAY, "随机开局应只生成灰棋");
        int cell = 0;
        while (board[cell] != 0) cell++;
        place(g, board, cell, GomokuLogic.BLACK, "灰棋不占轮次");
        undo(g, board, new int[]{1, cell, 0});
        undo(g, board, record);
        check(g.nextStone(board) == GomokuLogic.BLACK, "撤销灰棋不换手");
    }
}

String result;
try {
    turns(GomokuLogic.INSTANCE);
    turns(TicTacToeLogic.INSTANCE);
    grayTurns();
    result = "PASS";
} catch (Throwable t) {
    result = "FAIL: " + t;
}
java.nio.file.Files.writeString(java.nio.file.Path.of("build/turns_result.txt"), result + "\n");
System.out.println(result);

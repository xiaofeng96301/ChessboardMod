package com.chessboard.setup;

import com.chessboard.api.BoardGameLogic;
import com.chessboard.api.DiceBoard;
import com.chessboard.game.FlightChessLogic;

/** 数据包中的一份固定开局。校验全盘之后才一次提交，失败保留 Java 开局。 */
record SetupLayout(String board, String mode, int rows, int cols, int[] pieces) {
    void apply(String id, String action, BoardGameLogic g, int[] target) {
        if (!id.equals(board) || !action.equals(mode) || rows != g.rows() || cols != g.cols()
                || pieces == null || pieces.length != target.length || pieces.length != rows * cols)
            throw new IllegalArgumentException("board, mode or dimensions");
        int[] totals = new int[4];
        for (int i = 0; i < pieces.length; i++) {
            int p = pieces[i];
            if (g instanceof DiceBoard dice && i == dice.diceCell()) {
                if (!dice.isDice(p)) throw new IllegalArgumentException("missing die");
                continue;
            }
            if (p == 0) continue;
            boolean valid = p > 0 && switch (g.codePrefix()) {
                case "xq" -> p < 32 && (p & 7) != 0;
                case "ic" -> p < 16 && (p & 7) >= 1 && (p & 7) <= 6;
                case "wz", "tb" -> p <= 3;
                case "jz" -> p <= 2;
                case "fx" -> {
                    int packed = 0;
                    for (int team = 0; team < 4; team++) {
                        int count = FlightChessLogic.count(p, team);
                        totals[team] += count;
                        packed = FlightChessLogic.withCount(packed, team, count);
                    }
                    yield packed == p;
                }
                default -> false;
            };
            if (!valid) throw new IllegalArgumentException("piece at cell " + i);
        }
        if (g.codePrefix().equals("fx")) for (int n : totals)
            if (n != 4) throw new IllegalArgumentException("flight team size");
        System.arraycopy(pieces, 0, target, 0, target.length);
    }
}

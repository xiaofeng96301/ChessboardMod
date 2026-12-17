package com.chessboard.client.renderer;

import com.chessboard.api.BoardGameLogic;
import com.chessboard.api.DiceBoard;

/** 同一份更新标签携带棋盘和最后一次操作。0 专用于旧服务端（允许差量推断）。 */
record MotionSignal(int sequence, int from, int to, int piece) {
    boolean fresh(int previous, boolean baseline) {
        return !baseline && sequence != 0 && sequence != previous;
    }

    boolean roll(int previous, boolean baseline, BoardGameLogic g) {
        return fresh(previous, baseline) && from == -1 && piece == 0
                && g instanceof DiceBoard dice && to == dice.diceCell();
    }

    /** null 表示旧协议；NONE 表示明确没有走子，不应把重置或导入猜成走子。 */
    BoardGameLogic.Move move(int previous, boolean baseline, BoardGameLogic g, int[] before, int[] after) {
        if (sequence == 0) return null;
        if (!fresh(previous, baseline) || from < 0 || from >= before.length || to < 0 || to >= after.length
                || from == to || piece == 0 || BoardGameLogic.countOf(g, before[from], piece) == 0
                || BoardGameLogic.countOf(g, after[to], piece) == 0) return BoardGameLogic.Move.NONE;
        return new BoardGameLogic.Move(from, to, piece);
    }
}

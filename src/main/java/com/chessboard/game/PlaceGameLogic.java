package com.chessboard.game;

import com.chessboard.api.BoardGameLogic;

/**
 * 落子类游戏（五子棋/井字棋）：点击空格放置棋子，双方轮流。
 */
public interface PlaceGameLogic extends BoardGameLogic {

    int firstStone();
    int secondStone();

    /** 规则实例由多盘共享。只统计本盘双方的落子，灰色障碍不占轮次。 */
    default int nextStone(int[] pieces) {
        int first = firstStone(), second = secondStone();
        int count = 0;
        for (int piece : pieces) {
            if (piece == first || piece == second) count++;
        }
        return (count & 1) == 0 ? first : second;
    }

    @Override
    default ClickResult onClick(int[] pieces, int selRow, int selCol, int clickRow, int clickCol) {
        int cell = idx(clickRow, clickCol);
        if (pieces[cell] != 0) return new ClickResult.None();
        pieces[cell] = nextStone(pieces);
        return new ClickResult.Place(clickRow, clickCol);
    }
}

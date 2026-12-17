package com.chessboard.api.event;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 服务端已完成的一次操作通知，非可取消的操作请求。格号按行优先，-1 表示不适用。
 * value 是移动/落下/翻开的棋子值、骰子点数，或 0（不适用）；mode 是开局标识或空串。
 * changes 是本操作的完整格子差分；相同点数的 ROLL 等事件允许为空。
 * MOVE 与其附带的 CAPTURE 描述同一操作，不要将两份差分当成两步棋。
 */
public record BoardEvent(Source source, Kind kind, List<CellChange> changes,
                         int fromCell, int toCell, int value, String mode) {
    public enum Kind { MOVE, CAPTURE, PLACE, FLIP, ROLL, UNDO, RESET, START, IMPORT }

    /** 使用持久化标识符而不是运行时世界、方块实体或可变坐标引用。 */
    public record Source(String dimension, int x, int y, int z, String gameId) {
        public Source {
            Objects.requireNonNull(dimension, "dimension");
            Objects.requireNonNull(gameId, "gameId");
        }
    }

    /** before/after 是棋类原始格值，可能代表一整叠棋子。 */
    public record CellChange(int cell, int before, int after) {
        public CellChange {
            if (cell < 0 || before == after) throw new IllegalArgumentException("Invalid cell change");
        }
    }

    public BoardEvent {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(kind, "kind");
        changes = List.copyOf(changes);
        mode = Objects.requireNonNullElse(mode, "");
        if (fromCell < -1 || toCell < -1) throw new IllegalArgumentException("Invalid cell index");
    }

    /** 立刻复制变化值，不持有棋盘数组。调用者须保证两个快照属于同一棋盘。 */
    public static BoardEvent between(Source source, Kind kind, int[] before, int[] after,
                                     int fromCell, int toCell, int value, String mode) {
        if (before.length != after.length) throw new IllegalArgumentException("Board sizes differ");
        if (fromCell >= after.length || toCell >= after.length) throw new IllegalArgumentException("Cell outside board");
        List<CellChange> changes = new ArrayList<>();
        for (int i = 0; i < after.length; i++) {
            if (before[i] != after[i]) changes.add(new CellChange(i, before[i], after[i]));
        }
        return new BoardEvent(source, kind, changes, fromCell, toCell, value, mode);
    }
}

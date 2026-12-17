package com.chessboard.client.renderer;

import java.util.Arrays;

/** 动态格只在棋盘变化或几何快照换代时重建。发布的数组不再修改。 */
final class RenderCells {
    static final int[] EMPTY = new int[0];

    static int[] collect(long[] wanted, boolean[] current, boolean[] previous) {
        int[] result = EMPTY;
        int n = 0;
        for (int i = 0; i < wanted.length; i++) {
            if (wanted[i] == 0 && !(current != null && current[i]) && !(previous != null && previous[i])) continue;
            if (n == result.length) result = Arrays.copyOf(result, Math.max(4, n * 2));
            result[n++] = i;
        }
        return n == result.length ? result : Arrays.copyOf(result, n);
    }

    static int[] winIndex(int total, int[] cells) {
        if (cells == null) return EMPTY;
        int[] result = new int[total];
        Arrays.fill(result, -1);
        for (int i = 0; i < cells.length; i++) {
            int c = cells[i];
            if (c >= 0 && c < total && result[c] < 0) result[c] = i;
        }
        return result;
    }
}

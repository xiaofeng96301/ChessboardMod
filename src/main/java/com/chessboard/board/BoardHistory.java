package com.chessboard.board;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

/** 新记录在前；hist2 仍是 [记录长度, 变化数, 格号, 旧值, ...] 的串接。 */
public final class BoardHistory {
    private static final int LIMIT = 100;
    private final Deque<int[]> entries = new ArrayDeque<>();

    public int size() { return entries.size(); }
    public boolean isEmpty() { return entries.isEmpty(); }
    public void clear() { entries.clear(); }

    public void record(int[] before, int[] after) {
        if (before.length != after.length) throw new IllegalArgumentException("Board dimensions changed");
        int count = 0;
        for (int i = 0; i < before.length; i++) if (before[i] != after[i]) count++;
        if (count == 0) return;
        int[] entry = new int[1 + 2 * count];
        entry[0] = count;
        for (int i = 0, k = 1; i < before.length; i++) {
            if (before[i] == after[i]) continue;
            entry[k++] = i;
            entry[k++] = before[i];
        }
        push(entry);
    }

    /** 开局规则提交的单步增量，避免持有外部可变数组。 */
    public void stage(int[] entry, int cells) {
        if (!valid(entry, 0, entry.length, cells)) throw new IllegalArgumentException("Invalid setup change");
        push(entry.clone());
    }

    private void push(int[] entry) {
        entries.push(entry);
        if (entries.size() > LIMIT) entries.removeLast();
    }

    public boolean undo(int[] pieces) {
        int[] entry = entries.peek();
        if (entry == null || !valid(entry, 0, entry.length, pieces.length)) return false;
        entries.pop();
        for (int k = 1; k < entry.length; k += 2) pieces[entry[k]] = entry[k + 1];
        return true;
    }

    public int[] flatten() {
        int length = 0;
        for (int[] entry : entries) length += 1 + entry.length;
        int[] flat = new int[length];
        int offset = 0;
        for (int[] entry : entries) {
            flat[offset++] = entry.length;
            System.arraycopy(entry, 0, flat, offset, entry.length);
            offset += entry.length;
        }
        return flat;
    }

    private static boolean valid(int[] flat, int start, int len, int cells) {
        if (len < 3 || len % 2 == 0 || len > flat.length - start || flat[start] != len / 2) return false;
        for (int k = start + 1; k < start + len; k += 2) if (flat[k] < 0 || flat[k] >= cells) return false;
        return true;
    }

    public void restore(int[] flat, int cells) {
        clear();
        if (flat == null) return;
        for (int i = 0; i < flat.length;) {
            int len = flat[i++];
            if (!valid(flat, i, len, cells)) {
                clear(); // 不保留截断的历史前缀
                return;
            }
            if (size() < LIMIT) entries.addLast(Arrays.copyOfRange(flat, i, i + len));
            i += len;
        }
    }
}

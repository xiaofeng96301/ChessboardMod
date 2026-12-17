package com.chessboard.client.renderer;

/** 每个 16³ 区块段共享。26.1.2 每层 32 MiB，按每面 128 字节给地形等留出 10 MiB。 */
final class SectionBudget {
    static final int LIMIT = 22 * 1024 * 1024 / 128;
    private int remaining = LIMIT;

    /** 整盘一次预留，失败不扣减，后面较小的棋盘仍有机会绘制。 */
    boolean reserve(long quads) {
        if (quads < 0 || quads > remaining) return false;
        remaining -= (int) quads;
        return true;
    }
}

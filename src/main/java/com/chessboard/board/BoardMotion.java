package com.chessboard.board;

/** 仅同步的最后一次动作，序号只比较是否变化，整型回绕不影响相邻事件。 */
public record BoardMotion(int seq, int from, int to, int piece) {
    public static final BoardMotion INITIAL = new BoardMotion(0, -1, -1, 0);
    // 客户端以 0 表示初始/无动作协议；所有实际操作均跳过该值。
    private int nextSequence() { return seq == -1 ? 1 : seq + 1; }

    public BoardMotion next() { return new BoardMotion(nextSequence(), -1, -1, 0); }
    public BoardMotion move(int source, int target, int value) { return new BoardMotion(nextSequence(), source, target, value); }
    public BoardMotion roll(int cell) { return new BoardMotion(nextSequence(), -1, cell, 0); }

    public void write(BoardData.Output out) {
        out.number().accept("motionSeq", seq);
        out.number().accept("motionFrom", from);
        out.number().accept("motionTo", to);
        out.number().accept("motionPiece", piece);
    }

    /** 首次收到的是区块基线，只记录序号；后续同序号不是新事件。 */
    public static BoardMotion read(BoardData.Input in, boolean baseline) {
        int seq = in.get("motionSeq", 0);
        return baseline ? new BoardMotion(seq, -1, -1, 0)
                : new BoardMotion(seq, in.get("motionFrom", -1), in.get("motionTo", -1), in.get("motionPiece", 0));
    }
}

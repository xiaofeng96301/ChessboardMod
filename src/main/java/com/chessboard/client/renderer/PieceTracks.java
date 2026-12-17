package com.chessboard.client.renderer;

import com.chessboard.api.BoardGameLogic;
import java.util.ArrayList;
import java.util.List;

/** 每条轨迹绑定最终棋盘中的一颗棋子；更新时替换不可变快照，逐帧只采样。 */
final class PieceTracks {
    enum Phase { RISING, HELD, TRAVELLING, LOWERING, REST }
    record Track(int cell, int index, int piece, Phase phase, PieceMotion path, long end) {
        Phase at(long now) {
            if (!path.done(now)) return phase;
            return phase == Phase.RISING ? Phase.HELD : Phase.REST;
        }
    }
    interface Geometry {
        void grid(int cell, float[] out);
        float height(int index);
    }
    static final Track[] EMPTY = new Track[0];
    private Track[] active = EMPTY;
    private int selected = -1, index;
    Track[] snapshot() { return active; }

    private Track find(int cell, int layer, int piece) {
        for (Track t : active)
            if (t.cell == cell && t.index == layer && t.piece == piece) return t;
        return null;
    }

    private static int last(BoardGameLogic g, int value, int piece) {
        for (int i = g.occupancy(value) - 1; i >= 0; i--)
            if (g.pieceAt(value, i) == piece) return i;
        return -1;
    }

    // 被吃的整叠也会减少；优先从上次选中的那颗找真正的进攻落点。
    private BoardGameLogic.Move move(BoardGameLogic g, int[] before, int[] after) {
        if (selected >= 0 && index < g.occupancy(before[selected])) {
            int p = g.pieceAt(before[selected], index);
            if (p != 0 && BoardGameLogic.countOf(g, before[selected], p) > BoardGameLogic.countOf(g, after[selected], p)) {
                for (int c = 0; c < after.length; c++) {
                    if (before[c] != after[c] && BoardGameLogic.countOf(g, after[c], p) > BoardGameLogic.countOf(g, before[c], p))
                        return new BoardGameLogic.Move(selected, c, p);
                }
            }
        }
        return BoardGameLogic.detectMove(g, before, after);
    }

    private Track route(BoardGameLogic g, Geometry geo, long now, Phase phase,
                        int src, int layer, int dst, int target, int piece) {
        Track old = find(src, layer, piece);
        float[] point = new float[2];
        geo.grid(src, point);
        float x = old == null ? point[0] : old.path.x(now);
        float z = old == null ? point[1] : old.path.z(now);
        float y = old == null ? geo.height(layer) : old.path.y(now);
        geo.grid(dst, point);
        boolean travel = phase == Phase.TRAVELLING;
        float endY = geo.height(target) + (phase == Phase.RISING ? g.pieceLift() : 0f);
        int duration = travel ? g.pieceMoveMs() : g.pieceLiftMs();
        float arc = travel ? Math.max(g.pieceLift() * 0.45f, g.pieceLift() - (y - geo.height(layer)) * 0.5f) : 0f;
        PieceMotion path = PieceMotion.between(now, duration, x, y, z, point[0], endY, point[1], arc);
        return new Track(dst, target, piece, phase, path, now + duration);
    }

    /** 返回新走子轨迹用于安排落地音；同一份数据重复到达时不重新计时。 */
    Track update(BoardGameLogic g, Geometry geo, long now, int[] before, int[] after,
                 boolean changed, int next, int nextIndex) {
        return update(g, geo, now, before, after, changed, next, nextIndex, null);
    }

    Track update(BoardGameLogic g, Geometry geo, long now, int[] before, int[] after,
                 boolean changed, int next, int nextIndex, BoardGameLogic.Move authoritative) {
        if (!changed && selected == next && index == nextIndex) return null;
        var mv = !changed ? BoardGameLogic.Move.NONE : authoritative != null ? authoritative : move(g, before, after);
        List<Track> tracks = new ArrayList<>();
        Track flight = null;
        if (!mv.isEmpty()) {
            int src = mv.fromCell(), dst = mv.toCell(), piece = mv.piece();
            int layer = selected == src && index < g.occupancy(before[src]) && g.pieceAt(before[src], index) == piece
                    ? index : last(g, before[src], piece);
            flight = route(g, geo, now, Phase.TRAVELLING, src, layer, dst, last(g, after[dst], piece), piece);
            tracks.add(flight);
        }
        for (Track t : active) {
            if (t.at(now) == Phase.REST || before[t.cell] != after[t.cell]) continue;
            if (next == t.cell && nextIndex == t.index) continue;
            if (selected == t.cell && index == t.index)
                tracks.add(route(g, geo, now, Phase.LOWERING, selected, index, selected, index, t.piece));
            else tracks.add(t);
        }
        if (next >= 0 && next < after.length && nextIndex >= 0 && nextIndex < g.occupancy(after[next])) {
            int p = g.pieceAt(after[next], nextIndex);
            if (flight == null || flight.cell != next || flight.index != nextIndex)
                tracks.add(route(g, geo, now, Phase.RISING, next, nextIndex, next, nextIndex, p));
        }
        selected = next >= 0 && next < after.length && nextIndex >= 0 ? next : -1;
        index = nextIndex;
        active = tracks.toArray(EMPTY);
        return flight;
    }
}

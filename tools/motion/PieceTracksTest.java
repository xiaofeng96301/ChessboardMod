package com.chessboard.client.renderer;

import com.chessboard.api.BoardGameLogic;
import com.chessboard.game.FlightChessLogic;

/** 纯 Java 回归：快速选中/反选、叠子转向、多棋子交错播放。 */
public class PieceTracksTest {
    static final PieceTracks.Geometry GEO = new PieceTracks.Geometry() {
        public void grid(int cell, float[] out) { out[0] = cell % 15; out[1] = cell / 15; }
        public float height(int layer) { return layer * 0.01f; }
    };
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        var g = FlightChessLogic.INSTANCE;
        var t = new PieceTracks();
        int[] a = new int[g.rows()*g.cols()];
        g.initBoard(a);
        t.update(g,GEO,0,a,a,false,28,0);
        var up = t.snapshot()[0];
        t.update(g,GEO,40,a,a,false,-1,0);
        var down = t.snapshot()[0];
        check(up.path().y(40) == down.path().y(40));
        t.update(g,GEO,60,a,a,false,28,0);
        check(t.snapshot()[0].path().y(60) == down.path().y(60));
        int[] b = a.clone();
        g.onClick(b,new BoardGameLogic.Selection(1,13,0),1,12,false);
        var first = t.update(g,GEO,90,a,b,true,-1,0);
        check(first.index()==1 && first.path().y(first.end())==0.01f);
        t.update(g,GEO,115,b,b,false,27,1);
        check(t.snapshot()[0].path().x(115)==first.path().x(115));
        t.update(g,GEO,160,b,b,false,181,0);
        int[] c=b.clone();
        g.onClick(c,new BoardGameLogic.Selection(12,1,0),1,12,false);
        var second=t.update(g,GEO,180,b,c,true,-1,0);
        check(second.cell()==27 && second.path().z(180)==12 && second.path().z(second.end())==1);
        check(second.piece()==FlightChessLogic.planeValue(1));
        check(t.update(g,GEO,190,c,c,false,-1,0)==null && t.snapshot()[0]==second);
        t.update(g,GEO,200,c,c,false,182,0);
        check(t.snapshot().length==2 && second.at(second.end())==PieceTracks.Phase.REST);
        var roll = new MotionSignal(2, -1, g.diceCell(), 0);
        check(roll.roll(1,false,g) && !roll.roll(2,false,g) && !roll.roll(1,true,g));
        check(new MotionSignal(3,-1,g.diceCell(),0).roll(2,false,g));
        var hint = new MotionSignal(4,181,27,second.piece());
        var move = hint.move(3,false,g,b,c);
        check(move.fromCell()==181 && move.toCell()==27);
        check(hint.move(4,false,g,b,c).isEmpty() && hint.move(3,true,g,b,c).isEmpty());
        check(new MotionSignal(5,-1,-1,0).move(4,false,g,b,c).isEmpty());
        check(new MotionSignal(0,0,0,0).move(4,false,g,b,c)==null);
        var fromNetwork = new PieceTracks().update(g,GEO,210,b,c,true,-1,0,move);
        check(fromNetwork.path().z(210)==12 && fromNetwork.cell()==27);
        System.out.println("PASS PieceTracks + MotionSignal");
    }
}

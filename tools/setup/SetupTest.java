package com.chessboard.setup;
import com.chessboard.game.*;
import java.util.Arrays;
public class SetupTest {
    public static void main(String[] args) {
        var g=FlightChessLogic.INSTANCE;
        int[] p=new int[225], target=new int[225];
        g.initBoard(p);
        var layout=new SetupLayout("flight","reset",15,15,p);
        layout.apply("flight","reset",g,target);
        if(!Arrays.equals(p,target)) throw new AssertionError();
        int[] initial=target.clone();
        for(int cell:new int[]{g.diceCell(), 27, 0}) {
            g.initBoard(p);
            p[cell]=cell==0?9999:0;
            try { layout.apply("flight","reset",g,target); throw new AssertionError(); }
            catch(IllegalArgumentException expected) { if(!Arrays.equals(target,initial)) throw new AssertionError(); }
        }
        System.out.println("PASS setup + atomic fallback");
    }
}

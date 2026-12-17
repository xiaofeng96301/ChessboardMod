package com.chessboard.client.renderer;

import com.chessboard.api.BoardGameLogic;
import com.chessboard.board.BoardData;
import com.chessboard.board.BoardMotion;
import com.chessboard.game.FlightChessLogic;
import java.util.Arrays;
import java.util.HashMap;

/** 使用实际字段适配器联测；不模拟原版网络时序。 */
public final class MotionRoundTripTest {
    private static final FlightChessLogic GAME = FlightChessLogic.INSTANCE;
    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static MotionSignal sync(BoardMotion action, int[] server, int[] client, boolean baseline) {
        var ints = new HashMap<String,Integer>();
        var arrays = new HashMap<String,int[]>();
        var strings = new HashMap<String,String>();
        var out = new BoardData.Output(ints::put, arrays::put, strings::put);
        BoardData.write(out, server, new BoardData.Settings(-1,-1,0,false,false), new String[13], null);
        action.write(out);
        check(!arrays.containsKey("hist2") && !ints.containsKey("histSize"), "network history");
        var in = new BoardData.Input(ints::getOrDefault, arrays::get, strings::get);
        BoardData.read(in, client, new String[13], null, id -> id, null);
        check(Arrays.equals(client,server), "board mismatch");
        var m = BoardMotion.read(in, baseline);
        return new MotionSignal(m.seq(),m.from(),m.to(),m.piece());
    }

    public static void main(String[] args) {
        int[] server = new int[GAME.rows()*GAME.cols()], client = server.clone();
        GAME.initBoard(server);
        var first = BoardMotion.INITIAL.roll(GAME.diceCell());
        check(!sync(first,server,client,true).roll(0,true,GAME), "chunk replay");
        var repeat = first.roll(GAME.diceCell());
        check(sync(repeat,server,client,false).roll(first.seq(),false,GAME), "same face");
        check(!sync(repeat,server,client,false).roll(repeat.seq(),false,GAME), "duplicate");
        GAME.onClick(server, new BoardGameLogic.Selection(1,13,0),1,12,false);
        var stack = repeat.move(28,27,1);
        sync(stack,server,client,false);
        int[] before = client.clone();
        GAME.onClick(server, new BoardGameLogic.Selection(12,1,0),1,12,false);
        var attack = stack.move(181,27,2);
        var move = sync(attack,server,client,false).move(stack.seq(),false,GAME,before,client);
        var flight = new PieceTracks().update(GAME,PieceTracksTest.GEO,0,before,client,true,-1,0,move);
        check(flight != null && flight.cell()==27 && flight.piece()==2 && flight.path().z(0)==12,"attacker");
        var reset = attack.next();
        GAME.initBoard(server);
        check(sync(reset,server,client,false).move(attack.seq(),false,GAME,before,client).isEmpty(),"reset");
        var limit = new BoardMotion(-1,-1,-1,0);
        check(sync(limit.roll(GAME.diceCell()),server,client,false).roll(-1,false,GAME),"rollover lost roll");
        check(limit.next().seq()!=0 && limit.move(28,27,1).seq()!=0,"reserved zero");
        System.out.println("PASS MotionRoundTrip: baseline, repeat, duplicate, attack, reset, rollover");
    }
}

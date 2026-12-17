package com.chessboard.client.renderer;

import com.chessboard.blockentity.ChessboardBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;

public class TrackerLifecycleTest {
    static final ChessboardAnimTracker TRACKER = ChessboardAnimTracker.INSTANCE;
    static final Minecraft MC = Minecraft.getInstance();

    static ChessboardBlockEntity start() {
        MC.level = new Level();
        var board = new ChessboardBlockEntity();
        MC.level.board = board;
        board.pieces[0] = board.pieces[3] = 5;
        TRACKER.updateAt(board, 1000);
        board.seq++;
        board.pieces[0] = 0;
        board.pieces[1] = 5;
        TRACKER.updateAt(board, 1000);
        if (TRACKER.get(board.getBlockPos()).tracks.snapshot().length != 1) throw new AssertionError("no flight");
        return board;
    }

    public static void main(String[] args) throws Exception {
        var board = start();
        var replacement = new ChessboardBlockEntity();
        MC.level.board = replacement;
        TRACKER.ensureBaseline(replacement);
        if (TRACKER.get(board.getBlockPos()).tracks.snapshot().length != 0) throw new AssertionError("stale flight");
        TRACKER.tick();
        TRACKER.playDue(2000);
        if (MC.level.sounds != 0) throw new AssertionError("replacement played old sound");
        start();
        MC.level = new Level();
        MC.level.board = new ChessboardBlockEntity();
        TRACKER.tick();
        if (TRACKER.get(board.getBlockPos()) != null) throw new AssertionError("stale dimension");
        start();
        MC.level = null;
        TRACKER.tick();
        var live = start();
        TRACKER.playDue(2000);
        TRACKER.playDue(2000);
        if (MC.level.sounds != 1) throw new AssertionError("expected one sound, got " + MC.level.sounds);
        for (int scenario=0; scenario<4; scenario++) {
            var b = start();
            long landing = 1000 + b.gameLogic().pieceMoveMs();
            b.seq++;
            b.from = scenario == 0 ? -1 : scenario == 3 ? 3 : 1;
            b.to = scenario == 0 ? -1 : 2;
            if (scenario != 3) b.pieces[1] = 0;
            if (scenario == 0) b.pieces[0] = 5;
            else b.pieces[2] = 5;
            if (scenario == 3) b.pieces[3] = 0;
            if (scenario != 2) TRACKER.updateAt(b, 1050);
            TRACKER.playDue(landing - 1);
            if (MC.level.sounds != 0) throw new AssertionError("early sound");
            if (scenario == 2) TRACKER.updateAt(b, landing);
            TRACKER.playDue(landing);
            if (MC.level.sounds != (scenario >= 2 ? 1 : 0)) throw new AssertionError("first landing: " + scenario);
            TRACKER.playDue(landing + 1000);
            int expected = scenario == 0 ? 0 : scenario == 1 ? 1 : 2;
            if (MC.level.sounds != expected) throw new AssertionError("scenario " + scenario + ": expected " + expected + ", got " + MC.level.sounds);
        }
        System.out.println("PASS tracker lifecycle: replace, dimension, disconnect, undo, redirect, landed, parallel");
    }
}

import com.chessboard.board.*;
import java.util.*;

public class BoardTest {
    static void check(boolean ok, String label) { if (!ok) throw new AssertionError(label); }
    public static void main(String[] args) {
        BoardHistory h = new BoardHistory();
        int[] a = {1,2,3,4}, b = {1,0,4,3};
        h.record(a,a);
        check(h.isEmpty(), "empty diff");
        h.record(a,b);
        int[] setup = {1,0,1};
        h.stage(setup,4);
        setup[2] = 55;
        int[] legacy = {3,1,0,1,7,3,1,2,2,3,3,4};
        check(Arrays.equals(h.flatten(),legacy), "hist2 exact bytes");
        h.restore(legacy,4);
        int[] p = {3,0,4,3};
        check(h.undo(p) && Arrays.equals(p,b) && h.undo(p) && Arrays.equals(p,a) && !h.undo(p), "multi-cell order");
        for (int i=0;i<117;i++) h.record(new int[]{i},new int[]{i+1});
        h.restore(h.flatten(),1);
        int[] cell = {117};
        for (int i=116;i>=17;i--) check(h.undo(cell) && cell[0]==i, "cap order");
        check(!h.undo(cell), "cap");
        for (int[] broken : new int[][]{{3,1,0,0,3,1},{3,2,0,1},{3,1,-1,1},{Integer.MAX_VALUE,2}}) {
            h.restore(broken,4);
            check(h.isEmpty(), "invalid history");
        }
        System.out.println("PASS BoardHistory");
        Map<String,Integer> ints = new HashMap<>();
        Map<String,int[]> arrays = new HashMap<>();
        Map<String,String> strings = new HashMap<>();
        var out = new BoardData.Output(ints::put,arrays::put,strings::put);
        var in = new BoardData.Input(ints::getOrDefault,arrays::get,strings::get);
        var flags = new BoardData.Settings(2,3,1,true,true,true);
        h.restore(legacy,4);
        BoardData.write(out,b,flags,new String[]{null,"oak",null},h);
        check(ints.get("boardDataVersion")==1 && ints.get("histSize")==2, "version and count");
        check(arrays.get("pieces")!=b, "detached snapshot");
        String[] skins = new String[3];
        h.clear();
        var loaded = BoardData.read(in,p,skins,h,id -> id,null);
        check(flags.equals(loaded) && Arrays.equals(p,b) && Arrays.equals(h.flatten(),legacy), "world and item");
        strings.put("mat0","ignore"); strings.put("mat1","birch"); ints.remove("boardDataVersion");
        BoardData.read(in,p,skins,h,id -> id,null);
        check(Arrays.equals(skins,new String[]{null,"oak","birch"}),"legacy skin fallback");
        ints.clear(); arrays.clear(); strings.clear();
        BoardData.write(out,b,flags,skins,null);
        check(!ints.containsKey("histSize") && !arrays.containsKey("hist2"), "no network history");
        check(BoardData.read(in,p,skins,null,id -> id,null).classicModel(), "network classic model");
        ints.put("classicModel",0);
        check(!BoardData.read(in,p,skins,null,id -> id,null).classicModel(), "network modern model");
        check(h.size()==2,"snapshot keeps history");
        arrays.clear(); ints.clear(); strings.clear();
        var empty = BoardData.read(in,p,skins,h,id -> id,v -> Arrays.fill(v,7));
        check(h.isEmpty() && Arrays.equals(p,new int[]{7,7,7,7}) && !empty.winFx() && !empty.classicModel() && empty.row()==-1,"legacy defaults");
        System.out.println("PASS BoardData");
        check(ints.keySet().stream().noneMatch(k -> k.startsWith("motion")), "transient only");
        var move = BoardMotion.INITIAL.move(181,27,2);
        move.write(out);
        var base = BoardMotion.read(in,true);
        check(base.seq()==1 && base.from()==-1 && base.to()==-1 && base.piece()==0, "no initial replay");
        check(BoardMotion.read(in,false).equals(move),"move event fields");
        var roll = move.roll(112);
        roll.write(out);
        check(BoardMotion.read(in,false).equals(new BoardMotion(2,-1,112,0)),"roll");
        var same = roll.roll(112);
        same.write(out);
        check(BoardMotion.read(in,false).equals(new BoardMotion(3,-1,112,0)),"repeat same face");
        check(same.next().equals(new BoardMotion(4,-1,-1,0)),"clear transient move");
        System.out.println("PASS BoardMotion");
        com.chessboard.api.skin.SkinSlots.register("test:stone", "Test");
        com.chessboard.api.skin.SkinSlots.freeze();
        String[] extended = new String[14];
        extended[13] = "minecraft:stone";
        BoardData.write(out,b,flags,extended,h);
        check("minecraft:stone".equals(strings.get("skin:test:stone")),"named slot key");
        extended[13] = null;
        BoardData.read(in,p,extended,h,id -> id,null);
        check("minecraft:stone".equals(extended[13]),"named slot roundtrip");
        System.out.println("PASS extension + persistence");
    }
}

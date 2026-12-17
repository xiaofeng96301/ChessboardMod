"""JDK 25；隔离验证真实注册代码，Minecraft 类型只提供最小编译替身。"""
from pathlib import Path
import re
import subprocess
import tempfile

here = Path(__file__).resolve().parent
base = here.parents[1] / 'src/main/java/com/chessboard'
models = base / 'client/renderer/PieceModels.java'
with tempfile.TemporaryDirectory(dir=here) as work:
    out = Path(work)
    def stub(pkg, name, body):
        (out / (name + '.java')).write_text(f'package {pkg}; public {body}', encoding='utf-8')
    pkg = 'com.chessboard'
    stub('net.minecraft.world.level.block.state', 'BlockState', '''class BlockState {
        public BlockState setValue(Object p, Object v) { return this; }
        public BlockState defaultBlockState() { return this; }
        public BlockState get() { return this; }
    }''')
    names = set(re.findall(r'ChessboardMod[.]([A-Z_]+)', models.read_text(encoding='utf-8')))
    state = 'net.minecraft.world.level.block.state.BlockState'
    stub(pkg, 'ChessboardMod', 'class ChessboardMod {' + ''.join(
        f'public static final {state} {name}=new {state}();' for name in names) + '}')
    stub(pkg+'.api', 'BoardGameLogic', 'interface BoardGameLogic { default int side(int p){ return 0; } }')
    stub(pkg+'.api', 'DiceBoard', 'interface DiceBoard { boolean isDice(int p); int faceOf(int p); }')
    for name in ['ChessChar','FlightTeam','ChessCharBlock','FlightPieceBlock','FlightDiceBlock']:
        stub(pkg+'.block', name, f'class {name} {{ public static final int TEAM=1, CHAR=2, FACE=3; public static {name} of(int... p){{return null;}} }}')
    for name in ['ChineseChess','Tafl','Chess','FlightChess','Gomoku','TicTacToe']:
        stub(pkg+'.game', name+'Logic', 'class '+name+'Logic implements com.chessboard.api.BoardGameLogic {' + '''
            public static final int KING=1, QUEEN=2, BISHOP=3, KNIGHT=4, ROOK=5, MUSCOVITE=6;
            public static int type(int p){return p;}
            public static boolean isHidden(int p){return false;}
            public static boolean isGray(int p){return false;}
            public static boolean isPlane(int p){return true;}
        }''')
    (out/'Check.java').write_text('''
import com.chessboard.api.client.*;
import com.chessboard.game.GomokuLogic;
import com.chessboard.client.renderer.PieceModels;
class Check {
    static class Variant extends GomokuLogic {
        public boolean equals(Object o){return o instanceof Variant;}
        public int hashCode(){return 1;}
    }
    static void reject(Runnable r){try {r.run(); throw new AssertionError();}catch(IllegalArgumentException expected){}}
    public static void main(String[] args){
        var a=new Variant(); var b=new Variant(); var c=new Variant();
        PieceModels original=PieceModels.of(a);
        assert PieceModels.of(a,true)==PieceModels.CLASSIC_GOMOKU;
        assert PieceModels.of(b,false)==original;
        var xq = new com.chessboard.game.ChineseChessLogic();
        assert PieceModels.of(xq,true)==PieceModels.CLASSIC_XIANGQI;
        assert PieceModels.of(xq,false)!=PieceModels.of(xq,true);
        var chess = new com.chessboard.game.ChessLogic();
        assert PieceModels.of(chess,true)==PieceModels.of(chess,false);
        assert original!=null && original==PieceModelRegistry.get("chessboard:gomoku");
        PieceModels legacy=(g,p)->null;
        PieceModels.register(Variant.class,legacy);
        assert PieceModels.of(a)==legacy;
        PieceModelRegistry.register("test:custom", (g,p)->null);
        PieceModelRegistry.bind(a,"test:custom"); PieceModelRegistry.bind(b,"chessboard:gomoku");
        assert PieceModels.of(a)==PieceModelRegistry.get("test:custom");
        assert PieceModels.of(b)==original && PieceModels.of(c)==legacy;
        PieceModelRegistry.bind(c,"test:custom"); assert PieceModels.of(a)==PieceModels.of(c);
        reject(()->PieceModelRegistry.register("test:custom",legacy));
        reject(()->PieceModelRegistry.register("NoNamespace",legacy));
        reject(()->PieceModelRegistry.bind(a,"test:unknown"));
        System.out.println("PASS named profiles / reuse / identity / legacy / rejection");
    }
}''',encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',out,models,base/'api/client/PieceModelProfile.java',
                    base/'api/client/PieceModelRegistry.java',*out.glob('*.java')],check=True)
    subprocess.run(['java','-ea','-cp',out,'Check'],check=True)

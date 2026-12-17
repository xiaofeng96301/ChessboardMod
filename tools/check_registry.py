"""Compile actual built-in BoardDefinition expressions and exercise both frame variants."""
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

root = Path(__file__).resolve().parents[1]
base = root / 'src/main/java/com/chessboard'
source = (base/'ChessboardMod.java').read_text(encoding='utf-8')
expected = ['chinese_chessboard','chess_board','gomoku_board','tictactoe_board',
            'flight_chess_board','tafl_7_board','tablut_board','tafl_11_board']
modes = ['darkstart','fulldarkstart','randomstart','peacefulstart','reset','tablut','brandubh','ardri','hnefatafl']
entries = re.findall(r'new BoardDefinition[(]"([a-z0-9_]+)",([^;]+)[)][)];', source)
if [key for key,_ in entries] != expected:
    raise AssertionError('Board ID/order mismatch: ' + str(entries))
commands = re.findall(r'(?:startCommand|boardCommand|Commands[.]literal)[(]"([a-z0-9_]+)"', source)
if sorted(commands) != sorted(modes + ['click','undo','import']):
    raise AssertionError('Command mismatch: ' + str(commands))
expressions = ',\n'.join('new BoardDefinition("'+key+'",'+args+')' for key,args in entries)
probe = '''import com.chessboard.api.BoardGameLogic;
import com.chessboard.api.registry.BoardDefinition;
import com.chessboard.game.*;
import java.util.*;
class CheckRegistry {
    static void require(boolean ok,String label) { if (!ok) throw new AssertionError(label); }
    public static void main(String[] args) {
        var boards = List.of(%s);
        int checks = 0;
        for (var b : boards) {
            require(b.framed().startActions().equals(b.frameless().startActions()), b.path()+" layout actions");
            for (var g : List.of(b.framed(), b.frameless())) {
                var shown = new HashSet<String>();
                for (var a : g.startActions()) {
                    require(shown.add(a.command()) && Arrays.asList(args).contains(a.command()),b.path()+" menu");
                }
                require(!shown.isEmpty(),b.path()+" empty menu");
                for (var mode : args) {
                    int[] cells = new int[g.rows()*g.cols()];
                    g.initBoard(cells);
                    cells[0] = 0;
                    int[] before = cells.clone();
                    var history = new ArrayList<int[]>();
                    var result = g.startBoard(cells,mode,history::add);
                    boolean supported = result != BoardGameLogic.Start.UNSUPPORTED;
                    require(supported == (mode.equals("reset") || shown.contains(mode)), b.path()+":"+mode);
                    if (!supported) require(Arrays.equals(cells,before) && history.isEmpty(),"changed unsupported mode");
                    checks++;
                }
            }
        }
        try {
            new BoardDefinition("invalid", ChessLogic.INSTANCE, GomokuLogic.INSTANCE);
            throw new AssertionError("incompatible layout accepted");
        } catch (IllegalArgumentException expected) { }
        for (var bad : List.of(List.of("randomstart","reset"), List.of("reset","reset"))) {
            var variant = new GomokuLogic(1f,14f) {
                @Override public List<StartAction> startActions() {
                    return bad.stream().map(s -> new StartAction(s,s)).toList();
                }
            };
            try {
                new BoardDefinition("bad_actions",GomokuLogic.INSTANCE,variant);
                throw new AssertionError("action order accepted");
            } catch (IllegalArgumentException expected) { }
        }
        System.out.println("PASS registry: 8 IDs, 12 command names, "+checks+" layout/mode pairs");
    }
}''' % expressions
with TemporaryDirectory(dir=root/'tools') as tmp:
    check = Path(tmp)/'CheckRegistry.java'
    check.write_text(probe,encoding='utf-8')
    sources = [p for sub in ('api','api/registry','api/skin','game') for p in (base/sub).glob('*.java')]
    subprocess.run(['javac','-encoding','UTF-8','-cp',tmp,'-d',tmp,*sources,check],check=True)
    subprocess.run(['java','-cp',tmp,'CheckRegistry',*modes],check=True)

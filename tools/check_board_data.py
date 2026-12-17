"""Check bundled board data. Run with python tools/check_board_data.py."""
import argparse
import json
from pathlib import Path
import subprocess
import sys
import tempfile

sys.dont_write_bytecode = True
import gen_chessboard_resources as resources

DATA = resources.DATA
ROOT = resources.ROOT


def require(condition, error):
    if not condition:
        raise SystemExit(f"FAIL: {error}")


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8"))


def check_recipes(baseline):
    resources.gen_recipes(True)
    tag = read_json(DATA / "tags/item/board_materials.json")
    values = tag["values"]
    require(len(values) == len(set(values)) == 19, "expected 19 distinct board materials")
    recipes = sorted((DATA / "recipe").glob("*.json"))
    require(len(recipes) == 16, "expected 16 board recipes")
    if baseline:
        for path in recipes:
            key = path.relative_to(ROOT).as_posix()
            original = json.loads(subprocess.check_output(
                ["git", "show", f"{baseline}:{key}"], cwd=ROOT))
            current = read_json(path)
            current["ingredient"] = values
            require(current == original, f"expanded recipe differs from {baseline}:{key}")
        print(f"PASS: 16 expanded recipes identical to {baseline} incl. IDs, variants and 19 ingredients")


# Keep the original block paths and Java mode IDs. Never export random or hidden starts.
SETUPS = {
    "chinese_chessboard": ("ChineseChessLogic.INSTANCE",),
    "chess_board": ("ChessLogic.INSTANCE",),
    "gomoku_board": ("GomokuLogic.INSTANCE",),
    "tictactoe_board": ("TicTacToeLogic.INSTANCE",),
    "flight_chess_board": ("FlightChessLogic.INSTANCE", "peacefulstart"),
    "tafl_7_board": ("TaflLogic.SMALL", "brandubh", "ardri"),
    "tablut_board": ("TaflLogic.NINE", "tablut"),
    "tafl_11_board": ("TaflLogic.LARGE", "hnefatafl"),
}
PROBE = """
import com.chessboard.api.BoardGameLogic;
import com.chessboard.game.*;
import java.util.Arrays;
class FixedBoardProbe {
    static void emit(BoardGameLogic game, String mode) {
        int[] p = new int[game.rows() * game.cols()];
        var result = game.startBoard(p, mode, rec -> { throw new AssertionError(mode); });
        var expected = mode.equals("peacefulstart") ? BoardGameLogic.Start.FLAGGED : BoardGameLogic.Start.PLAIN;
        if (result != expected) throw new AssertionError(mode + ": " + result);
        if (mode.equals("reset")) {
            int[] initial = new int[p.length];
            game.initBoard(initial);
            if (!Arrays.equals(initial, p)) throw new AssertionError("reset != initBoard");
        }
        System.out.println(game.rows() + " " + game.cols() + " " + Arrays.toString(p));
    }
    public static void main(String[] args) {
%s
    }
}
"""


def java_layouts():
    # Compile the working tree, not stale rule classes from the previous Gradle build.
    require(SETUPS.keys() == resources.BOARDS.keys(), "update SETUPS for the registered boards")
    entries = [(board, logic, mode) for board, (logic, *extra) in SETUPS.items()
               for mode in ("reset", *extra)]
    calls = "\n".join(f'        emit({logic}, "{mode}");' for _, logic, mode in entries)
    base = ROOT / "src/main/java/com/chessboard"
    sources = [path for folder in ("api", "game") for path in sorted((base / folder).glob("*.java"))]
    sources.append(base / "api/skin/SkinSlots.java")
    with tempfile.TemporaryDirectory(prefix=".board-probe-", dir=DATA) as temp:
        probe = Path(temp) / "FixedBoardProbe.java"
        probe.write_text(PROBE % calls, encoding="utf-8")
        subprocess.run(["javac", "-encoding", "UTF-8", "-proc:none", "-cp", temp, "-d", temp,
                        *sources, probe], check=True)
        lines = subprocess.check_output(["java", "-cp", temp, "FixedBoardProbe"], text=True).splitlines()
    require(len(lines) == len(entries), "missing layout from Java probe")
    for (board, _, mode), line in zip(entries, lines):
        rows, cols, cells = line.split(" ", 2)
        yield DATA / "board_setup" / board / f"{mode}.json", {
            "board": f"chessboard:{board}", "mode": mode,
            "rows": int(rows), "cols": int(cols), "pieces": json.loads(cells),
        }


def check_layouts(export):
    layouts = dict(java_layouts())
    cells = 0
    for path, expected in layouts.items():
        if export:
            resources.write_json(path, expected, False)
        require(path.exists(), f"missing layout: {path}")
        actual = read_json(path)
        require(isinstance(actual, dict) and actual.keys() == expected.keys(), f"{path}: fields")
        for key in ("board", "mode", "rows", "cols"):
            require(type(actual[key]) is type(expected[key]) and actual[key] == expected[key], f"{path}: {key}")
        pieces = actual["pieces"]
        require(isinstance(pieces, list) and len(pieces) == expected["rows"] * expected["cols"], f"{path}: size")
        for i, value in enumerate(expected["pieces"]):
            r, c = divmod(i, expected["cols"])
            require(type(pieces[i]) is int and pieces[i] == value,
                    f"{path} row={r} col={c}: {pieces[i]} != Java {value}")
            cells += 1
    print(f"PASS: {len(layouts)} fixed layouts, {cells} cells match Java startBoard")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", help="Compare expanded recipes to a pre-tag git revision")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--export", action="store_true", help="Regenerate built-in fixed layouts from Java, then check")
    mode.add_argument("--recipes-only", action="store_true", help="Check recipes without a JDK")
    args = parser.parse_args()
    check_recipes(args.baseline)
    if not args.recipes_only:
        check_layouts(args.export)

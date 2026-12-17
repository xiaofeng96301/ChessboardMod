"""Run from repository root: python tools/skin/check_skin.py (JDK 25 on PATH)."""
from pathlib import Path
from tempfile import TemporaryDirectory
import re
import subprocess

HERE = Path(__file__).resolve().parent
SRC = HERE.parents[1] / 'src/main/java/com/chessboard'
source = (SRC / 'SkinData.java').read_text(encoding='utf-8')
old = ['BOARD', 'CHINESE', 'CHESS_WHITE', 'CHESS_BLACK', 'GOMOKU_BLACK', 'GOMOKU_WHITE',
       'GOMOKU_GRAY', 'FLIGHT_RED', 'FLIGHT_YELLOW', 'FLIGHT_BLUE', 'FLIGHT_GREEN',
       'TABLUT_SWEDE', 'TABLUT_MUSCOVITE']
for i, name in enumerate(old):
    slots = (SRC / 'api/skin/SkinSlots.java').read_text(encoding='utf-8')
    if f'public static final int SLOT_{name} = {i};' not in slots:
        raise AssertionError(name)
    if f'public static final int SLOT_{name} = SkinSlots.SLOT_{name};' not in source:
        raise AssertionError(name)
if not re.search(r'int BOARD_SLOT *= *0;', (SRC / 'api/BoardGameLogic.java').read_text(encoding='utf-8')):
    raise AssertionError('BOARD_SLOT')
with TemporaryDirectory(dir=HERE) as out:
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, SRC / 'api/skin/SkinSlots.java',
                    HERE / 'SkinSlotsTest.java'], check=True)
    for order in [('test:one', 'other:sub/path'), ('other:sub/path', 'test:one'), ('test:one',)]:
        subprocess.run(['java', '-cp', out, 'SkinSlotsTest', *order], check=True)

"""python tools/board/check_board.py [JDK_HOME] — pure Java, no Gradle classes required."""
import os
from pathlib import Path
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent
SRC = HERE.parents[1] / 'src/main/java/com/chessboard/board'
HOME = sys.argv[1] if len(sys.argv) > 1 else os.getenv('JAVA_HOME')
BIN = Path(HOME) / 'bin' if HOME else Path()
with tempfile.TemporaryDirectory(dir=HERE) as output:
    subprocess.run([BIN / 'javac', '-encoding', 'UTF-8', '-d', output,
                    *sorted(SRC.glob('*.java')), SRC.parent / 'api/skin/SkinSlots.java', HERE / 'BoardTest.java'], check=True)
    subprocess.run([BIN / 'java', '-cp', output, 'BoardTest'], check=True)

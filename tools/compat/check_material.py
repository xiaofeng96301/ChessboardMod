"""隔离运行材质契约测试；临时类文件放在测试目录并自动清理。"""
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory

here = Path(__file__).resolve().parent
adapter = here.parents[1] / 'src/main/java/com/chessboard/client/compat/MaterialInfoAdapter.java'
with TemporaryDirectory(dir=here) as out:
    run(['javac', '-encoding', 'UTF-8', '-d', out, adapter, here/'MaterialInfoAdapterTest.java'], check=True)
    run(['java', '-ea', '-cp', out, 'MaterialInfoAdapterTest'], check=True)

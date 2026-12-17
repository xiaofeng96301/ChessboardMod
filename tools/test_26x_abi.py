"""独立验证 ABI 验收门：无需游戏依赖，使用当前 PATH 中的 JDK。"""
import pathlib
import subprocess
import sys
import tempfile

CHECK = pathlib.Path(__file__).resolve().with_name('check_26x_abi.py')


def run(*args, expected=0):
    result = subprocess.run(args, capture_output=True)
    if result.returncode != expected:
        raise AssertionError((args, result.returncode, result.stdout, result.stderr))


with tempfile.TemporaryDirectory() as directory:
    base = pathlib.Path(directory)
    api, caller = base / 'Api.java', base / 'Use.java'
    caller.write_text('class Use { static class Inside { void call() {'
                      'new net.minecraft.Api().ping(); } } }', encoding='utf-8')
    for name, method in [('old', 'ping'), ('new', 'renamed')]:
        api.write_text('package net.minecraft; public class Api { public void '
                       + method + '() {} }', encoding='utf-8')
        run('javac', '-d', base / name, api)
        run('jar', 'cf', base / (name + '.jar'), '-C', base / name, '.')
    run('javac', '-cp', base / 'old.jar', '-d', base / 'consumer', caller)
    for name, classes, expected in [('old', 'consumer', 0), ('new', 'consumer', 1),
                                    ('old', 'absent', 2), ('old', 'old', 2)]:
        run(sys.executable, CHECK, base / (name + '.jar'), '--classes', base / classes,
            expected=expected)
        print('PASS', name, classes, 'exit', expected)

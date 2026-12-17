#!/usr/bin/env bash
# 运行：JAVA_HOME=/path/to/jdk-25 bash tools/check_motion_and_rules.sh
# 从源码编译规则、槽位 API、轨迹和测试，不读旧版 Gradle class。
# 仅验证纯 Java 路径，不替代 NeoForge 构建或游戏验收。
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
base=src/main/java/com/chessboard
mkdir -p build
run=$(mktemp -d build/board-check.XXXXXXXX)
echo "Result directory: $run"
mkdir "$run/build"
javac -version
javac -encoding UTF-8 -cp "$run" -d "$run" "$base"/{api,api/registry,api/skin,game,board}/*.java \
    "$base"/client/renderer/{PieceMotion,PieceTracks,MotionSignal,RenderCells,GomokuMesh,SectionBudget}.java tools/motion/{PieceTracksTest,RenderCellsTest,MotionRoundTripTest,SectionBudgetTest}.java
cd "$run"
java -cp . com.chessboard.client.renderer.PieceTracksTest
java -cp . com.chessboard.client.renderer.MotionRoundTripTest
java -cp . com.chessboard.client.renderer.RenderCellsTest
java -cp . com.chessboard.client.renderer.SectionBudgetTest
# JShell 内部异常并不一定改变进程退出码，还要检查这次运行新生成的结果。
check() {
    local test=$1 result=build/$2_result.txt
    if ! jshell --class-path . -q "../../tools/check_$test.jsh" - < /dev/null > "$test.log" 2>&1 ||
        [[ ! -f "$result" || "$(<"$result")" != PASS ]]; then
        echo "FAIL $test: inspect $PWD/$test.log and $result" >&2
        exit 1
    fi
    echo "PASS $test"
}
check flight_rules rules_test
check tafl_start tafl_test
check tafl_capture tafl_capture
check win_conditions win_conditions
check turns turns
check piece_motion piece_motion

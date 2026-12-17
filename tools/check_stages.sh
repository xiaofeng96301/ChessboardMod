#!/usr/bin/env bash
# JDK 25 + Python，从源码独立编译；不代替游戏运行验收。
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ -n "${JAVA_HOME:-}" ]]; then export PATH="$JAVA_HOME/bin:$PATH"; fi
bash tools/check_motion_and_rules.sh
python tools/motion/check_lifecycle.py
python tools/check_registry.py
python tools/check_piece_assets.py
python tools/board/check_board.py
python tools/skin/check_skin.py
python tools/compat/check_models.py
python tools/compat/check_material.py
python tools/test_26x_abi.py
python tools/gen_chessboard_resources.py --check
python tools/check_board_data.py
out=$(mktemp -d build/integration-check.XXXXXXXX)
base=src/main/java/com/chessboard
javac -encoding UTF-8 -cp "$out" -d "$out" "$base"/{api,api/skin,game,api/event}/*.java "$base/setup/SetupLayout.java" tools/setup/SetupTest.java tools/events/BoardEventsTest.java
java -cp "$out" com.chessboard.setup.SetupTest
java -cp "$out" BoardEventsTest
git diff --check

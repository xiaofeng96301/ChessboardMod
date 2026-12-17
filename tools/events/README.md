# 棋盘事件：实体接线与验收

仅依赖 Java。由**逻辑服务端**在一次棋局操作成功、状态和历史均已提交后发布。事件仅通知，不能取消；不要从客户端动画、读档、渲染回调、同步包重放或胜利特效推断业务事件。

## 接线

```java
import com.chessboard.api.event.BoardEvent;
import com.chessboard.api.event.BoardEvents;

// 在服务端成功操作后。dimension 和 gameId 为稳定的带命名空间标识符。
var source = new BoardEvent.Source(dimension, x, y, z, gameId);
var move = BoardEvent.between(source, BoardEvent.Kind.MOVE, before, after,
        fromCell, toCell, movingPiece, "");
BoardEvents.post(move);
if (captured) {
    BoardEvents.post(new BoardEvent(source, BoardEvent.Kind.CAPTURE, move.changes(),
            fromCell, toCell, 0, ""));
}
// 独立投骰操作，重复点数也发，value 为 1..6 而非格子编码。
BoardEvents.post(source, BoardEvent.Kind.ROLL, before, after, -1, diceCell, face, "");
```

- before 是操作前的独立快照，after 是提交后的棋盘。复用已有快照；若只为事件创建额外快照，可在操作前用 BoardEvents.hasListeners() 决定是否采集。没有快照时跳过通知，不跳过业务。
- 每步 MOVE 可附加一次 CAPTURE（包括多子夹击、返航），两者是同一手的两种通知。由规则决定是否吃子，不能仅凭目标格非空或总数减少判断。差分用格号升序记录原始格值，包含返航和堆叠。缺少统一的单颗被吃棋子编码时 value 使用 0。
- PLACE / FLIP 只需 toCell，value 为棋子；UNDO / IMPORT / RESET / START 两个格号均用 -1，value 为 0。START 的 mode 传开局标识；默认重置只发 RESET，不再发 START。失败、无效点击和选中不发布。
- 订阅是进程级同步回调，同一次分发按注册顺序进行。避免同步回写同一棋盘；在订阅者卸载或服务器停止时关闭句柄。普通运行时异常会记日志并隔离，不吞掉 JVM Error。

```java
BoardEvents.Subscription handle = BoardEvents.subscribe(event -> {
    if (event.kind() == BoardEvent.Kind.ROLL) System.out.println(event.value());
});
// 所有者停止时
handle.close();
```

## 独立验收

仓库根目录，JDK 25，Bash：

```bash
mkdir -p tools/events/.classes
javac -encoding UTF-8 -Xlint:all -Werror -d tools/events/.classes src/main/java/com/chessboard/api/event/*.java tools/events/BoardEventsTest.java
java -cp tools/events/.classes BoardEventsTest
```

预期一次带 expected test exception 的警告，之后打印 PASS 并退出 0。此测试不加载 Minecraft；实体接入后仍需实机验证仅服务端每次操作通知一次。

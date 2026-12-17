package com.chessboard.api.event;

import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * 纯 Java 同步事件总线。由服务端在棋局提交后调用，按注册顺序通知，既不重放也不跨线程调度。
 * 监听器应快速返回，避免同步修改同一棋盘；订阅变动从下一次分发起生效。
 */
public final class BoardEvents {
    private static final System.Logger LOG = System.getLogger(BoardEvents.class.getName());
    private static final CopyOnWriteArrayList<Registration> LISTENERS = new CopyOnWriteArrayList<>();

    private BoardEvents() {}

    public interface Subscription extends AutoCloseable {
        @Override void close();
    }

    // 每次订阅有独立身份：同一个回调注册两次，重复关闭仅移除对应的那一次。
    private static final class Registration implements Subscription {
        private final Consumer<BoardEvent> listener;
        private Registration(Consumer<BoardEvent> listener) { this.listener = listener; }
        @Override public void close() { LISTENERS.remove(this); }
    }

    public static Subscription subscribe(Consumer<BoardEvent> listener) {
        Registration registration = new Registration(Objects.requireNonNull(listener, "listener"));
        LISTENERS.add(registration);
        return registration;
    }

    /** 仅用于跳过无订阅时额外的快照工作，不应用于决定是否执行业务操作。 */
    public static boolean hasListeners() { return !LISTENERS.isEmpty(); }

    public static void post(BoardEvent.Source source, BoardEvent.Kind kind, int[] before, int[] after,
                            int fromCell, int toCell, int value, String mode) {
        if (hasListeners()) post(BoardEvent.between(source, kind, before, after, fromCell, toCell, value, mode));
    }

    /** 支持复用已有差分；单个监听器的运行时异常不会阻断其他订阅者。 */
    public static void post(BoardEvent event) {
        Objects.requireNonNull(event, "event");
        for (Registration registration : LISTENERS) {
            try {
                registration.listener.accept(event);
            } catch (RuntimeException ex) {
                LOG.log(System.Logger.Level.WARNING, "Board listener failed: " + event.kind() + " " + event.source(), ex);
            }
        }
    }
}

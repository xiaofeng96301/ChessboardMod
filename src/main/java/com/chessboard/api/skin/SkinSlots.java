package com.chessboard.api.skin;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * 皮肤槽位的公共注册入口（纯 Java）。扩展在模组启动的公共注册阶段调用
 * {@link #register}，两端注册同一组 ID。框架在注册结束、创建棋盘之前调用
 * {@link #freeze}；此后用 {@link #index} 获取运行时下标，不在注册阶段缓存下标。
 * 扩展按 ID 排序，安装别的扩展后下标可能变化；持久化用 {@link #key} 或稳定 ID。
 */
public final class SkinSlots {
    private SkinSlots() {}

    /** 历史 skin0..skin12 编号上限（不含）；不要用它分配运行时数组。 */
    public static final int LEGACY_COUNT = 13;

    // 固定存档编号；规则层无需引用 Minecraft 皮肤解析器。
    public static final int SLOT_BOARD = 0;
    public static final int SLOT_CHINESE = 1;
    public static final int SLOT_CHESS_WHITE = 2;
    public static final int SLOT_CHESS_BLACK = 3;
    public static final int SLOT_GOMOKU_BLACK = 4;
    public static final int SLOT_GOMOKU_WHITE = 5;
    public static final int SLOT_GOMOKU_GRAY = 6;
    public static final int SLOT_FLIGHT_RED = 7;
    public static final int SLOT_FLIGHT_YELLOW = 8;
    public static final int SLOT_FLIGHT_BLUE = 9;
    public static final int SLOT_FLIGHT_GREEN = 10;
    public static final int SLOT_TABLUT_SWEDE = 11;
    public static final int SLOT_TABLUT_MUSCOVITE = 12;
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private record Slot(String id, String label) {}
    private static final List<Slot> BUILTINS = List.of(
            new Slot("chessboard:board", "棋盘"),
            new Slot("chessboard:chinese", "象棋"),
            new Slot("chessboard:chess_white", "白子"),
            new Slot("chessboard:chess_black", "黑子"),
            new Slot("chessboard:gomoku_black", "黑棋"),
            new Slot("chessboard:gomoku_white", "白棋"),
            new Slot("chessboard:gomoku_gray", "灰棋"),
            new Slot("chessboard:flight_red", "红队"),
            new Slot("chessboard:flight_yellow", "黄队"),
            new Slot("chessboard:flight_blue", "蓝队"),
            new Slot("chessboard:flight_green", "绿队"),
            new Slot("chessboard:tablut_swede", "护王方"),
            new Slot("chessboard:tablut_muscovite", "捉王方"));

    private record Table(List<Slot> slots, Map<String, Integer> indices, boolean frozen) {
        static Table of(List<Slot> slots, boolean frozen) {
            Map<String, Integer> indices = new HashMap<>();
            for (int i = 0; i < slots.size(); i++) {
                if (indices.put(slots.get(i).id(), i) != null)
                    throw new IllegalStateException("Duplicate slot: " + slots.get(i).id());
            }
            return new Table(List.copyOf(slots), Map.copyOf(indices), frozen);
        }
    }
    private static final Map<String, Slot> pending = new TreeMap<>();
    private static volatile Table table = Table.of(BUILTINS, false);

    /** ID 必须带命名空间，label 是菜单中显示的短名。重复 ID 或冻结后注册均报错。 */
    public static synchronized void register(String id, String label) {
        if (table.frozen()) throw new IllegalStateException("Skin slots are frozen");
        if (id == null || !ID.matcher(id).matches() || label == null || label.isBlank())
            throw new IllegalArgumentException("Invalid skin slot: " + id);
        if (table.indices().containsKey(id) || pending.putIfAbsent(id, new Slot(id, label)) != null)
            throw new IllegalArgumentException("Duplicate skin slot: " + id);
    }

    /** 仅供框架启动时调用；客户端与集成服务端可重复调用。 */
    public static synchronized void freeze() {
        if (table.frozen()) return;
        List<Slot> all = new ArrayList<>(BUILTINS);
        all.addAll(pending.values());
        table = Table.of(all, true);
        pending.clear();
    }

    public static boolean frozen() { return table.frozen(); }
    /** 冻结前只可见内置槽位。 */
    public static int count() { return table.slots().size(); }
    public static String id(int slot) { return table.slots().get(slot).id(); }
    /** 未注册或尚未冻结的扩展返回 -1。 */
    public static int index(String id) { return id == null ? -1 : table.indices().getOrDefault(id, -1); }
    public static String label(int slot) {
        var slots = table.slots();
        return slot >= 0 && slot < slots.size() ? slots.get(slot).label() : "样式";
    }
    /** 存档、物品与同步标签统一使用；新增扩展不占用旧数字键。 */
    public static String key(int slot) {
        String id = id(slot);
        return slot < LEGACY_COUNT ? "skin" + slot : "skin:" + id;
    }
}

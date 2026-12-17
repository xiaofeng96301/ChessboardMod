package com.chessboard.board;

import com.chessboard.api.skin.SkinSlots;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntBiFunction;
import java.util.function.UnaryOperator;

/** 世界/物品/同步共用字段。无版本的 v0 仍可载入；v1 保留旧键及 hist2 编码。 */
public final class BoardData {
    private BoardData() {}
    public static final int VERSION = 1;
    public record Output(ObjIntConsumer<String> number, BiConsumer<String, int[]> array,
                         BiConsumer<String, String> text) {}
    public record Input(ToIntBiFunction<String, Integer> number, Function<String, int[]> array,
                        Function<String, String> text) {
        public int get(String name, int fallback) { return number.applyAsInt(name, fallback); }
    }
    public record Settings(int row, int col, int index, boolean peaceful, boolean winFx, boolean classicModel) {
        public Settings(int row, int col, int index, boolean peaceful, boolean winFx) {
            this(row,col,index,peaceful,winFx,false);
        }
    }

    /** history 为 null 表示网络快照：不发送、不还原历史。 */
    public static void write(Output out, int[] pieces, Settings flags, String[] skins, BoardHistory history) {
        out.array.accept("pieces", pieces.clone());
        out.number.accept("selRow", flags.row);
        out.number.accept("selCol", flags.col);
        out.number.accept("selIdx", flags.index);
        out.number.accept("flightMode", flags.peaceful ? 1 : 0);
        out.number.accept("winFx", flags.winFx ? 1 : 0);
        out.number.accept("classicModel", flags.classicModel ? 1 : 0);
        for (int i = 0; i < skins.length; i++) if (skins[i] != null) out.text.accept(SkinSlots.key(i), skins[i]);
        if (history != null) {
            out.number.accept("boardDataVersion", VERSION);
            out.number.accept("histSize", history.size());
            if (!history.isEmpty()) out.array.accept("hist2", history.flatten());
        }
    }

    /** 调用者决定缺少棋子时恢复默认布局（世界）还是保留当前布局（物品、网络）。 */
    public static Settings read(Input in, int[] pieces, String[] skins, BoardHistory history,
                                UnaryOperator<String> legacySkin, java.util.function.Consumer<int[]> missingBoard) {
        int[] loaded = in.array.apply("pieces");
        boolean hasBoard = loaded != null && loaded.length == pieces.length;
        if (hasBoard) System.arraycopy(loaded, 0, pieces, 0, pieces.length);
        else if (missingBoard != null) missingBoard.accept(pieces);
        int version = in.get("boardDataVersion", 0);
        for (int i = 0; i < skins.length; i++) {
            String id = in.text.apply(SkinSlots.key(i));
            skins[i] = id == null || id.isBlank() ? null : id;
            // v0 在棋盘槽插入前用 mat0.. 存材质枚举；新键优先。
            if (version == 0 && i > 0 && i <= 6 && skins[i] == null)
                skins[i] = legacySkin.apply(in.text.apply("mat" + (i - 1)));
        }
        if (history != null) history.restore(hasBoard && in.get("histSize", 0) > 0
                ? in.array.apply("hist2") : null, pieces.length);
        return new Settings(in.get("selRow", -1), in.get("selCol", -1), in.get("selIdx", 0),
                in.get("flightMode", 0) == 1, in.get("winFx", 0) == 1, in.get("classicModel", 0) == 1);
    }
}

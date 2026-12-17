package com.chessboard.network;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** 界面导入使用当前容器；棋盘坐标由服务端菜单决定。 */
public record ImportBoardPayload(int menuId, String code) implements CustomPacketPayload {
    public static final int MAX_LENGTH = 2000;
    public static final Type<ImportBoardPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath("chessboard", "import_board"));
    public static final StreamCodec<ByteBuf, ImportBoardPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ImportBoardPayload::menuId,
            ByteBufCodecs.stringUtf8(MAX_LENGTH), ImportBoardPayload::code, ImportBoardPayload::new);

    @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
}

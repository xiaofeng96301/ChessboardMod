package com.chessboard.api.client;

import com.chessboard.api.BoardGameLogic;
import net.minecraft.world.level.block.state.BlockState;

/** 客户端模型配置。区块构建线程也会调用，提供者应只读且线程安全。 */
@FunctionalInterface
public interface PieceModelProfile {
    /** 主模型；null 使用框架默认模型。 */
    BlockState model(BoardGameLogic logic, int piece);
    /** 可选汉字、图标等附加模型。 */
    default BlockState overlay(BoardGameLogic logic, int piece) { return null; }
}

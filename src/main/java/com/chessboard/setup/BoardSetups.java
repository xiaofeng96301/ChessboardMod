package com.chessboard.setup;

import com.chessboard.ChessboardMod;
import com.chessboard.blockentity.ChessboardBlockEntity;
import com.google.gson.Gson;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import java.io.IOException;
import java.util.Set;

/** 固定开局仅在服务端执行 start 时读取当前资源包；不会影响已保存的对局。 */
public final class BoardSetups {
    private static final Gson GSON = new Gson();
    private static final Set<String> FIXED = Set.of("reset", "peacefulstart", "tablut", "brandubh", "ardri", "hnefatafl");
    private BoardSetups() {}

    public static void apply(ChessboardBlockEntity be, String mode, int[] pieces) {
        if (!FIXED.contains(mode) || !(be.getLevel() instanceof ServerLevel level)) return;
        var board = BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock());
        if (board == null || !board.getNamespace().equals("chessboard")) return;
        var path = Identifier.fromNamespaceAndPath(board.getNamespace(), "board_setup/" + board.getPath() + "/" + mode + ".json");
        var resource = level.getServer().getResourceManager().getResource(path);
        if (resource.isEmpty()) return;
        try (var reader = resource.get().openAsReader()) {
            SetupLayout layout = GSON.fromJson(reader, SetupLayout.class);
            if (layout == null) throw new IllegalArgumentException("empty layout");
            layout.apply(board.toString(), mode, be.gameLogic(), pieces);
        } catch (IOException | RuntimeException e) {
            ChessboardMod.LOGGER.warn("[chessboard] 开局 {} 读取失败，保留内置布局: {}", path, e.toString());
        }
    }
}

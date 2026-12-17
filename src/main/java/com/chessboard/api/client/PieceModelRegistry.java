package com.chessboard.api.client;

import com.chessboard.api.BoardGameLogic;
import com.chessboard.client.renderer.PieceModels;
import com.chessboard.game.*;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 客户端初始化时先 register("modid:pieces", profile)，再 bind(logic, "modid:pieces")。
 * 带框、无框分别绑定其长期存活的规则实例；不要绑定每次对局临时创建的对象。
 * 未显式绑定的实例仍走 PieceModels 旧类注册表。绑定只影响客户端，不写入存档。
 */
public final class PieceModelRegistry {
    private PieceModelRegistry() {}
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Map<String, PieceModels> profiles = new HashMap<>();
    // 登记极少，读取频繁。IdentityHashMap 区分内容相等但渲染方案不同的两个规则实例。
    private static volatile IdentityHashMap<BoardGameLogic, PieceModels> bindings = new IdentityHashMap<>();

    static { initBuiltins(); }

    @SuppressWarnings("deprecation")
    private static void initBuiltins() {
        var builtins = PieceModels.REGISTRY;
        profiles.put("chessboard:chinese_chess", builtins.get(ChineseChessLogic.class));
        profiles.put("chessboard:chess", builtins.get(ChessLogic.class));
        profiles.put("chessboard:gomoku", builtins.get(GomokuLogic.class));
        profiles.put("chessboard:tictactoe", builtins.get(TicTacToeLogic.class));
        profiles.put("chessboard:tafl", builtins.get(TaflLogic.class));
        profiles.put("chessboard:flight_chess", builtins.get(FlightChessLogic.class));
    }

    public static synchronized void register(String id, PieceModelProfile profile) {
        Objects.requireNonNull(profile, "profile");
        if (!ID.matcher(id).matches()) throw new IllegalArgumentException("Invalid model profile ID: " + id);
        if (profiles.containsKey(id)) throw new IllegalArgumentException("Duplicate model profile: " + id);
        profiles.put(id, new PieceModels() {
            public BlockState model(BoardGameLogic g, int piece) { return profile.model(g, piece); }
            public BlockState overlay(BoardGameLogic g, int piece) { return profile.overlay(g, piece); }
        });
    }

    public static synchronized PieceModelProfile get(String id) { return profiles.get(id); }

    public static synchronized void bind(BoardGameLogic logic, String id) {
        Objects.requireNonNull(logic, "logic");
        PieceModels profile = profiles.get(id);
        if (profile == null) throw new IllegalArgumentException("Unknown model profile: " + id);
        var next = new IdentityHashMap<>(bindings);
        next.put(logic, profile);
        bindings = next;
    }

    /** 仅查显式绑定；渲染时由 PieceModels.of 统一进行旧注册表回退。 */
    public static PieceModels bound(BoardGameLogic logic) { return bindings.get(logic); }
}

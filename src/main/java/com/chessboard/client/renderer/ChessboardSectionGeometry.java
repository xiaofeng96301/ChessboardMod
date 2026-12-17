package com.chessboard.client.renderer;

import com.chessboard.ChessboardMod;
import com.chessboard.SkinData;
import com.chessboard.block.ChessboardBlock;
import com.chessboard.blockentity.ChessboardBlockEntity;
import com.chessboard.api.BoardGameLogic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.AddSectionGeometryEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 把静止的棋子烘焙进区块几何（性能优化核心）。
 *
 * <p>方块实体渲染器每帧要为每颗棋子提交一次模型（五子棋满盘 225 次），
 * 这里改为在区块网格构建时一次性写入顶点，之后每帧零开销。
 *
 * <p>几何是<b>静态</b>的：只有区块重建时才刷新。因此
 * <ul>
 *   <li>正在动画的棋子由 {@link ChessboardAnimTracker} 标记后从烘焙中排除，交给渲染器逐帧画；</li>
 *   <li>棋身和字面共享整盘预算，一起绘制或一起跳过；</li>
 *   <li>动画结束、数据变化时由 tracker 触发区块重建。</li>
 * </ul>
 *
 * <p>线程模型：事件处理器在<b>主线程</b>运行，注册的 renderer 在<b>网格 worker 线程</b>运行。
 * 世界数据只能在处理器里读取并拷成快照，renderer 里不得触碰 Level / 方块实体。
 */
public final class ChessboardSectionGeometry {

    // 共用 SectionBudget，按 26.1.2 较小的上传缓冲预留空间。
    /** 降级告警只发一次，别每个区块刷屏 */
    private static final AtomicBoolean BUDGET_WARNED = new AtomicBoolean();

    private ChessboardSectionGeometry() {}

    /** 棋盘客户端数据变化 → 更新动画状态并重建所在区块（由 ChessboardBlockEntity 的钩子调用） */
    public static void onBoardDataChanged(ChessboardBlockEntity be) {
        Level level = be.getLevel();
        if (level == null || !level.isClientSide()) return;
        ChessboardAnimTracker t = ChessboardAnimTracker.INSTANCE;
        t.update(be);
        t.markDirty(be.getBlockPos());
    }

    /** 每 tick 驱动动画到期扫描（动画结束后把棋子烘回几何） */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        ChessboardAnimTracker.INSTANCE.tick();
    }

    @SubscribeEvent
    public static void onAddSectionGeometry(AddSectionGeometryEvent event) {
        Level level = event.getLevel();
        BlockPos origin = event.getSectionOrigin();
        int cy = SectionPos.blockToSectionCoord(origin.getY());
        int cx = SectionPos.blockToSectionCoord(origin.getX());
        int cz = SectionPos.blockToSectionCoord(origin.getZ());

        // 不强制加载区块；棋盘只占 1 格，必然只属于一个区块
        if (!(level.getChunk(cx, cz, ChunkStatus.FULL, false) instanceof LevelChunk chunk)) return;

        // 先扫有没有棋盘 —— 绝大多数区块没有，这样能避免每次网格重建都去取模型集合
        List<ChessboardBlockEntity> boards = null;
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (!(be instanceof ChessboardBlockEntity board)) continue;
            if (SectionPos.blockToSectionCoord(board.getBlockPos().getY()) != cy) continue;
            if (boards == null) boards = new ArrayList<>();
            boards.add(board);
        }
        if (boards == null) return; // 不注册 renderer，保留空区块优化

        BlockStateModelSet models;
        try {
            models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
        } catch (Exception e) {
            return; // 模型尚未初始化完成
        }

        // 主线程按本次重建时的玩家位置排序，不能在网格线程读取玩家。
        var player = Minecraft.getInstance().player;
        if (player != null && boards.size() > 1) {
            var focus = player.blockPosition();
            boards.sort(java.util.Comparator.comparingDouble((ChessboardBlockEntity b) -> b.getBlockPos().distSqr(focus))
                    .thenComparingLong(b -> b.getBlockPos().asLong()));
        }
        List<BoardGeometrySnapshot> snaps = new ArrayList<>(boards.size());
        for (ChessboardBlockEntity board : boards) snaps.add(snapshot(board, origin, models));

        final List<BoardGeometrySnapshot> list = snaps;
        final BlockPos sectionOrigin = origin;
        event.addRenderer(ctx -> emit(ctx, sectionOrigin, list, models));
    }

    /** 主线程：把棋盘状态拷贝成 worker 线程可安全只读的快照 */
    private static BoardGeometrySnapshot snapshot(ChessboardBlockEntity board, BlockPos origin,
                                                  BlockStateModelSet models) {
        BoardGameLogic g = board.gameLogic();
        int total = g.rows() * g.cols();
        int[] pieces = board.pieces().clone();
        ChessboardAnimTracker.INSTANCE.ensureBaseline(board);
        boolean[] excluded = ChessboardAnimTracker.INSTANCE.exclusionSnapshot(board.getBlockPos(), total);

        // 主线程预构建方块状态：worker 线程不碰注册表
        Map<Integer, BlockState> states = new HashMap<>();
        Map<Integer, BlockState> charStates = new HashMap<>();
        // 表按「单颗棋子的值」建：飞行棋一格可能堆着好几颗（和平开局还允许混编），
        // 发射时要按颗取值，所以这里先把每个格子展开一遍
        for (int cellValue : pieces) {
            for (int i = 0, c = g.occupancy(cellValue); i < c; i++) {
                int p = g.pieceAt(cellValue, i);
                if (p == 0 || states.containsKey(p)) continue;
                states.put(p, ChessboardPieceGeometry.stateFor(g, p, board.classicModel()));
                BlockState cs = ChessboardPieceGeometry.charStateFor(g, p, board.classicModel());
                if (cs != null) charStates.put(p, cs);
            }
        }
        BlockPos bp = board.getBlockPos();
        BlockState boardState = board.getBlockState();
        return new BoardGeometrySnapshot(bp, bp.subtract(origin),
                boardState.getValue(ChessboardBlock.FACING),
                g, pieces, excluded, states, charStates, boardState,
                resolveSkinned(board, models));
    }

    /** 主线程：把各槽位的皮肤方块 ID 解析成贴图（没设 / 解析不出来的槽留 null） */
    private static TextureAtlasSprite[] resolveSkinned(ChessboardBlockEntity board, BlockStateModelSet models) {
        String[] ids = board.skins();
        TextureAtlasSprite[] sprites = new TextureAtlasSprite[ids.length];
        for (int i = 0; i < sprites.length; i++) {
            sprites[i] = ChessboardPieceGeometry.skinSprite(SkinData.stateOf(ids[i]), models);
        }
        return sprites;
    }

    /** worker 线程：把静止棋子发射进区块顶点缓冲 */
    private static void emit(AddSectionGeometryEvent.SectionRenderingContext ctx, BlockPos sectionOrigin,
                             List<BoardGeometrySnapshot> snaps, BlockStateModelSet models) {
        float[] pos = new float[2];
        var budget = new SectionBudget();
        int skipped = 0, skippedSkins = 0;
        // 所有棋盘皮肤优先。基础棋盘由原版绘制，不消耗本模组的额外预算。
        for (var s : snaps) {
            var skin = s.skinSprites()[SkinData.SLOT_BOARD];
            if (skin != null && !ChessboardPieceGeometry.emitBoardSkin(context(ctx, models, s), s.boardState(), skin, budget)) {
                skippedSkins++;
            }
        }
        for (BoardGeometrySnapshot s : snaps) {
            BoardGameLogic g = s.logic();
            int cols = g.cols();
            TextureAtlasSprite[] skins = s.skinSprites();
            var ec = context(ctx, models, s);
            long cost = 0;
            for (int cell = 0; cell < s.pieces().length; cell++) {
                int value = s.pieces()[cell];
                if (value == 0 || s.excluded()[cell]) continue;
                for (int i = 0, n = g.occupancy(value); i < n; i++) {
                    int piece = g.pieceAt(value, i);
                    if (piece == 0 || s.states().get(piece) == null) continue;
                    cost += ChessboardPieceGeometry.pieceCost(ec, s.states().get(piece));
                    cost += ChessboardPieceGeometry.pieceCost(ec, s.charStates().get(piece));
                }
            }
            if (!budget.reserve(cost)) {
                skipped++;
                continue;
            }
            for (int row = 0; row < g.rows(); row++) {
                for (int col = 0; col < cols; col++) {
                    int cell = row * cols + col;
                    int cellValue = s.pieces()[cell];
                    if (cellValue == 0 || s.excluded()[cell]) continue;
                    ChessboardPieceGeometry.gridPos(g, s.facing(), row, col, pos);
                    // 一格可能堆着多颗（和平开局允许混编）：按颗发射，第 i 颗往上垒一层
                    for (int i = 0, count = g.occupancy(cellValue); i < count; i++) {
                        int piece = g.pieceAt(cellValue, i);
                        if (piece == 0) continue;
                        BlockState state = s.states().get(piece);
                        if (state == null) continue;
                        // 每方各自一个皮肤槽，所以同一块棋盘上不同阵营的棋子贴图可以不一样
                        int slot = SkinData.slotFor(g, piece);
                        TextureAtlasSprite skin = slot >= 0 && slot < skins.length ? skins[slot] : null;
                        float lift = ChessboardPieceGeometry.stackLift(g, i);
                        ChessboardPieceGeometry.emitPiece(ec, state, pos[0], pos[1], lift, g, s.facing(), piece, false, skin);
                        // 汉字：贴在棋子圆片上的第二层（本模组贴图，皮肤不会覆盖它）
                        BlockState charState = s.charStates().get(piece);
                        if (charState != null) {
                            ChessboardPieceGeometry.emitPiece(ec, charState, pos[0], pos[1], lift, g, s.facing(), piece, true, skin);
                        }
                    }
                }
            }

        }

        if ((skipped > 0 || skippedSkins > 0) && BUDGET_WARNED.compareAndSet(false, true)) {
            ChessboardMod.LOGGER.warn("区块段 {} 超过 {} 面预算，跳过 {} 盘静态棋子、{} 盘附加皮肤，棋局数据不受影响。",
                    sectionOrigin, SectionBudget.LIMIT, skipped, skippedSkins);
        }
    }

    private static ChessboardPieceGeometry.EmitContext context(AddSectionGeometryEvent.SectionRenderingContext ctx,
                                                                BlockStateModelSet models, BoardGeometrySnapshot s) {
        return new ChessboardPieceGeometry.EmitContext(ctx, models, s.boardPos(),
                s.offset().getX(), s.offset().getY(), s.offset().getZ());
    }
}

package com.chessboard.client.renderer;

import com.chessboard.SkinData;
import com.chessboard.api.BoardGameLogic;
import com.chessboard.api.DiceBoard;
import com.chessboard.block.ChessboardBlock;
import com.chessboard.blockentity.ChessboardBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * 客户端棋盘动画状态中心（仅主线程访问）。
 *
 * <p>区块几何是<b>静态</b>的 —— {@code AddSectionGeometryEvent} 只在区块重建时重新生成几何，
 * 所以逐帧动画的棋子必须从烘焙几何里排除，改由方块实体渲染器逐帧绘制。
 * 本类维护「哪些格子当前在动画中」，是两条渲染路径唯一的状态来源：
 * <ul>
 *   <li>区块几何（worker 线程）：跳过 {@link #exclusionSnapshot} 标记为 true 的格子</li>
 *   <li>方块实体渲染器（主线程）：只为 {@link #isDynamic} 为 true 的格子画模型，文字始终由它画</li>
 * </ul>
 *
 * <p><b>维护须知：以后新增任何逐帧动画，都必须把受影响的格子写进
 * {@link BoardAnim#dynamicUntil}（在 {@link #recompute} 里加一行），
 * 否则该棋子会被静默烘焙成静止的，动画消失且画面出现重影。</b>
 */
public final class ChessboardAnimTracker {

    public static final ChessboardAnimTracker INSTANCE = new ChessboardAnimTracker();

    /** 五子棋连五胜利动画总时长（毫秒） */
    public static final int WIN_ANIM_MS = 1100;

    private final Map<BlockPos, BoardAnim> boards = new HashMap<>();

    /** 等着播的「棋子落地」音效（走子动画结束时按材质播，见 {@link #schedulePlaceSound}） */
    private final List<PendingSound> pendingSounds = new ArrayList<>();

    /** 待播音效：到轨迹终点时在 (x,y,z) 播一声 */
    private record PendingSound(ChessboardBlockEntity owner, PieceTracks.Track flight, double x, double y, double z, SoundEvent sound,
                                float volume, float pitch) {}

    private ChessboardAnimTracker() {}

    /** 单块棋盘的动画状态（包内可见，供 {@link ChessboardRenderer} 读取） */
    static final class BoardAnim {
        ChessboardBlockEntity owner;
        BlockPos pos;
        BoardGameLogic logic;
        int[] prevPieces;
        final PieceTracks tracks = new PieceTracks();
        int flipRow = -1, flipCol = -1;
        int[] winCells;
        long flipMs, winMs;
        /** 飞行棋骰子上一次被掷出的时刻（0 = 从未掷过） */
        long rollMs;
        int lastSequence;
        /** 每格期望由渲染器绘制：0 = 交给几何烘焙，非 0 = 渲染器画。只在数据变化时重算（见 {@link #recompute}） */
        long[] dynamicUntil;
        int[] renderCells = RenderCells.EMPTY, winIndex = RenderCells.EMPTY;

        void refreshCells() {
            renderCells = RenderCells.collect(dynamicUntil, curExcluded, prevExcluded);
        }
        /**
         * 最近两代「几何快照的排除集」。
         *
         * <p>网格是异步重建的，我们观测不到它何时换成新的，但渲染器必须画的恰恰是
         * <b>当前显示的那份网格所排除的格子</b>。取最近两代快照的并集即可给出严格保证：
         * 显示的网格要么是当前代要么是上一代，并集必然覆盖它 → 不会出现空档。
         * 多画的只有「本代刚释放」的格子，而它们此刻动画早已播完、处于静止姿态，
         * 与烘焙的完全一致，看不出重影。
         */
        boolean[] curExcluded;
        boolean[] prevExcluded;
    }

    // ── 状态更新（主线程，由方块实体客户端数据钩子驱动）──

    /**
     * 棋盘数据变化时更新动画状态。首次接触只记录基线，不触发动画。
     * 调用方随后需要 {@link #markDirty} 一次。
     */
    public void update(ChessboardBlockEntity be) {
        updateAt(be, System.nanoTime() / 1_000_000L);
    }

    void updateAt(ChessboardBlockEntity be, long now) {
        BlockPos pos = be.getBlockPos();
        BoardGameLogic g = be.gameLogic();
        int total = g.rows() * g.cols();
        int[] pieces = be.pieces();
        int selRow = be.selRow(), selCol = be.selCol();

        BoardAnim a = boards.get(pos);
        boolean baseline = a == null || a.owner != be || a.logic != g || a.prevPieces.length != total;
        if (baseline) {
            a = new BoardAnim();
            a.owner = be;
            a.pos = pos;
            a.prevPieces = pieces.clone();
            a.dynamicUntil = new long[total];
            boards.put(pos, a);
        }
        a.logic = g;

        boolean changed = !Arrays.equals(pieces, a.prevPieces);
        var signal = new MotionSignal(be.motionSeq(), be.motionFrom(), be.motionTo(), be.motionPiece());
        var move = signal.move(a.lastSequence, baseline, g, a.prevPieces, pieces);
        if (signal.roll(a.lastSequence, baseline, g)) a.rollMs = now;
        a.lastSequence = signal.sequence();
        var previousTracks = a.tracks.snapshot();
        var flight = a.tracks.update(g, new PieceTracks.Geometry() {
            public void grid(int cell, float[] out) {
                ChessboardPieceGeometry.gridPos(g, facingOf(be), cell / g.cols(), cell % g.cols(), out);
            }
            public float height(int index) { return ChessboardPieceGeometry.stackLift(g, index); }
        }, now, a.prevPieces, pieces, changed, selRow < 0 ? -1 : selRow * g.cols() + selCol, be.selIdx(), move);
        var active = a.tracks.snapshot();
        if (active != previousTracks && !pendingSounds.isEmpty()) {
            // 未落地就被撤销或改向的轨迹失效；已经落地、尚待下一 tick 发声的仍保留。
            pendingSounds.removeIf(sound -> sound.owner() == be && sound.flight().end() > now
                    && !containsTrack(active, sound.flight()));
        }
        if (flight != null) schedulePlaceSound(be, g, flight);
        if (changed) {
            // 暗棋翻面：由棋类自己认（BoardGameLogic#isFlipTransition），这里不再 instanceof
            a.flipRow = a.flipCol = -1;
            for (int i = 0; i < total; i++) {
                if (g.isFlipTransition(a.prevPieces[i], pieces[i])) {
                    a.flipRow = i / g.cols(); a.flipCol = i % g.cols(); a.flipMs = now;
                    break;
                }
            }
            // 旧版没有事件序号，只能根据点数变化推断。
            if (signal.sequence() == 0 && g instanceof DiceBoard db
                    && a.prevPieces[db.diceCell()] != pieces[db.diceCell()]) {
                a.rollMs = now;
            }

            System.arraycopy(pieces, 0, a.prevPieces, 0, total);
        }

        // 棋盘未开启胜利效果时跳过计算。
        int[] win = be.winFx() ? g.winCells(pieces) : null;
        if (!Arrays.equals(win, a.winCells)) {
            a.winCells = win != null ? win.clone() : null;
            a.winIndex = RenderCells.winIndex(total, win);
            if (win != null) a.winMs = baseline ? now - WIN_ANIM_MS : now;
        }

        recompute(a, now);
        a.refreshCells();
    }

    private static boolean containsTrack(PieceTracks.Track[] active, PieceTracks.Track flight) {
        for (var track : active) if (track == flight) return true;
        return false;
    }

    /**
     * 排一声「棋子落地」的音效。
     *
     * <p>位置取落点那一格的格心（和棋子画在同一个位置）；音效和音量/音调都按<b>棋子当前用的方块</b>取 ——
     * 皮肤槽里放的哪个方块就发哪个方块的放置音（和原版 {@code BlockItem} 放方块时同一套公式：
     * 音量 {@code (volume+1)/2}、音调 {@code pitch*0.8}），没设皮肤时用默认的<b>去皮橡木</b>。
     */
    private void schedulePlaceSound(ChessboardBlockEntity be, BoardGameLogic g, PieceTracks.Track flight) {
        int piece = flight.piece(), row = flight.cell() / g.cols(), col = flight.cell() % g.cols();
        Level level = Minecraft.getInstance().level;
        if (level == null || !level.isClientSide()) return;
        float[] grid = new float[2];
        ChessboardPieceGeometry.gridPos(g, facingOf(be), row, col, grid);
        BlockPos pos = be.getBlockPos();
        SoundType st = materialFor(be, g, piece).getSoundType();
        pendingSounds.add(new PendingSound(be, flight,
                pos.getX() + grid[0], pos.getY() + g.pieceHeight(), pos.getZ() + grid[1],
                st.getPlaceSound(), (st.getVolume() + 1f) / 2f, st.getPitch() * 0.8f));
    }

    /** 这颗棋子当前用的材质：皮肤槽里设了就用那个方块，否则默认去皮橡木（棋盘边框那个木头） */
    private static BlockState materialFor(ChessboardBlockEntity be, BoardGameLogic g, int piece) {
        String[] skins = be.skins();
        int slot = SkinData.slotFor(g, piece);
        String id = slot >= 0 && slot < skins.length ? skins[slot] : null;
        BlockState state = id == null ? null : SkinData.stateOf(id);
        return state != null ? state : Blocks.STRIPPED_OAK_LOG.defaultBlockState();
    }

    private static net.minecraft.core.Direction facingOf(ChessboardBlockEntity be) {
        return be.getBlockState().getValue(ChessboardBlock.FACING);
    }

    /** 客户端每 tick 一次：把到点的落地音效播掉（主线程，和 {@link #update} 同一个线程） */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        INSTANCE.playDue(System.nanoTime() / 1_000_000L);
    }

    void playDue(long now) {
        List<PendingSound> queue = pendingSounds;
        if (queue.isEmpty()) return;
        Level level = Minecraft.getInstance().level;
        if (level == null) { queue.clear(); return; }
        Iterator<PendingSound> it = queue.iterator();
        while (it.hasNext()) {
            PendingSound p = it.next();
            if (p.flight().end() > now) continue;
            it.remove();
            if (level.getBlockEntity(p.owner().getBlockPos()) != p.owner()) continue;
            level.playLocalSound(p.x(), p.y(), p.z(), p.sound(), SoundSource.BLOCKS,
                    p.volume(), p.pitch(), false);
        }
    }

    /** 依据当前动画状态重算每格截止时刻 */
    private static void recompute(BoardAnim a, long now) {
        BoardGameLogic g = a.logic;
        int cols = g.cols();
        long[] d = a.dynamicUntil;
        Arrays.fill(d, 0L);

        for (PieceTracks.Track t : a.tracks.snapshot()) {
            if (t.at(now) == PieceTracks.Phase.REST) continue;
            long until = t.phase() == PieceTracks.Phase.RISING ? Long.MAX_VALUE : t.end();
            d[t.cell()] = Math.max(d[t.cell()], until);
        }
        // 暗棋翻面
        mark(d, a.flipRow, a.flipCol, cols, a.flipMs + g.pieceFlipMs(), now);
        // 骰子翻滚：骰子格交还给渲染器逐帧画
        if (g instanceof DiceBoard db) {
            mark(d, db.diceCell() / cols, db.diceCell() % cols, cols, a.rollMs + db.diceRollMs(), now);
        }
        // 连五胜利：整条连线一起动
        if (a.winCells != null && a.winMs + WIN_ANIM_MS > now) {
            long until = a.winMs + WIN_ANIM_MS;
            for (int c : a.winCells) {
                if (c >= 0 && c < d.length) d[c] = Math.max(d[c], until);
            }
        }
    }

    private static void mark(long[] d, int row, int col, int cols, long until, long now) {
        if (row < 0 || until <= now) return;
        int c = row * cols + col;
        if (c >= 0 && c < d.length) d[c] = Math.max(d[c], until);
    }

    /** 渲染器兜底：确保条目存在（只建基线，不触发动画、无需重建几何） */
    public void ensureBaseline(ChessboardBlockEntity be) {
        BoardAnim current = boards.get(be.getBlockPos());
        if (current != null && current.owner == be && current.logic == be.gameLogic()) return;
        update(be); // 首次调用只记录基线后返回
    }

    // ── 查询 ──

    /**
     * 方块实体渲染器用：该格是否由渲染器绘制 —— 取最近两代几何快照的并集（理由见
     * {@link BoardAnim#curExcluded}）。
     */
    public boolean isDynamic(BlockPos pos, int cell) {
        BoardAnim a = boards.get(pos);
        if (a == null || cell < 0) return false;
        return in(a.curExcluded, cell) || in(a.prevExcluded, cell);
    }

    private static boolean in(boolean[] arr, int cell) {
        return arr != null && cell < arr.length && arr[cell];
    }

    /**
     * 区块几何用：快照出「不应烘焙」的格子，并把代数往前推一位
     * （当前代 → 上一代，最新状态 → 当前代）。只有主线程调用。
     */
    public boolean[] exclusionSnapshot(BlockPos pos, int total) {
        BoardAnim a = boards.get(pos);
        if (a == null || a.dynamicUntil == null || a.dynamicUntil.length != total) return new boolean[total];
        if (a.prevExcluded == null || a.prevExcluded.length != total) a.prevExcluded = new boolean[total];
        if (a.curExcluded == null || a.curExcluded.length != total) a.curExcluded = new boolean[total];
        boolean[] tmp = a.prevExcluded;
        a.prevExcluded = a.curExcluded;
        a.curExcluded = tmp;
        for (int i = 0; i < total; i++) {
            a.curExcluded[i] = a.dynamicUntil[i] != 0;
        }
        a.refreshCells();
        return a.curExcluded.clone(); // 副本交给 worker 线程只读
    }

    BoardAnim get(BlockPos pos) { return boards.get(pos); }

    // ── 区块重建 ──

    /**
     * 标记棋盘所在区块需要重建几何。
     *
     * <p>必须走 {@link net.minecraft.client.multiplayer.ClientLevel#setSectionDirtyWithNeighbors}，
     * <b>不能</b>用 {@code LevelRenderer.setSectionDirty} —— 后者在 26.2 被删除了，
     * 调用会在收到棋盘数据包时抛 {@code NoSuchMethodError} 直接崩客户端。
     *
     * <p>而这里用的入口在 26.1.2 和 26.2 都存在，且两版语义一致
     * （26.1.2 上它同样转发给 {@code LevelRenderer.setSectionDirtyWithNeighbors}），
     * 所以同一个 jar 可以同时跑两个版本。顺带把邻接区块也标脏 —— 棋子可能跨区块边界。
     */
    public void markDirty(BlockPos pos) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        level.setSectionDirtyWithNeighbors(
                SectionPos.blockToSectionCoord(pos.getX()),
                SectionPos.blockToSectionCoord(pos.getY()),
                SectionPos.blockToSectionCoord(pos.getZ()));
    }

    /**
     * 每客户端 tick（20Hz）：只负责清理已消失棋盘的条目。
     *
     * <p><b>这里不做任何「动画到期后交还几何」的动作</b> —— 交还只发生在下一次数据变化时
     * （{@link #update} → {@link #recompute} 重算）。这样「几何排除集」和「渲染器绘制集」
     * 永远一起变化，不存在「几何还没烘回去、渲染器却已经停手」的空档。
     * 之前靠计时器 / 重建代数握手来交还，都会因为重建请求被吞掉而让棋子消失。
     */
    public void tick() {
        Level level = Minecraft.getInstance().level;
        if (level == null) {
            pendingSounds.clear();
            boards.clear();
            return;
        }
        Iterator<Map.Entry<BlockPos, BoardAnim>> it = boards.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<BlockPos, BoardAnim> e = it.next();
            // 方块实体已消失（区块卸载/棋盘被拆）→ 清理
            if (level.getBlockEntity(e.getKey()) != e.getValue().owner) {
                it.remove();
            }
        }
    }
}

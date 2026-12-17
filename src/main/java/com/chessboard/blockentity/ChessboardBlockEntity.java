package com.chessboard.blockentity;

import com.chessboard.SkinData;
import com.chessboard.block.ChessboardBlock;
import com.chessboard.api.BoardGameLogic;
import com.chessboard.api.BoardGameLogic.ClickResult;
import com.chessboard.board.BoardHistory;
import com.chessboard.board.BoardData;
import com.chessboard.board.BoardMotion;
import com.chessboard.api.DiceBoard;
import com.chessboard.api.event.BoardEvent;
import com.chessboard.api.event.BoardEvents;
import com.chessboard.setup.BoardSetups;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

/**
 * 通用棋盘方块实体 —— 框架核心。
 * 负责棋子存储、选中、走棋历史、悔棋、重置、网络同步。
 * 具体规则通过 {@link ChessboardBlock#getGameLogic(BlockState)} 获取。
 */
public class ChessboardBlockEntity extends BlockEntity {

    public static BlockEntityType<ChessboardBlockEntity> TYPE;

    /**
     * 客户端数据变化钩子（客户端注入，避免通用类引用客户端类）。
     * 用于更新动画状态并触发所在区块的几何重建。
     */
    public static Consumer<ChessboardBlockEntity> clientDataHook = be -> {};

    // 瞬时表现事件不写入世界或棋盘物品。
    private BoardMotion motion = BoardMotion.INITIAL;
    private boolean receivedBaseline;
    public int motionSeq() { return motion.seq(); }
    public int motionFrom() { return motion.from(); }
    public int motionTo() { return motion.to(); }
    public int motionPiece() { return motion.piece(); }

    private BoardGameLogic logic;
    private int[] pieces;
    private int selRow = -1, selCol = -1;
    /**
     * 选中格里的第几颗棋子。只有「一格多颗」用得上 —— 飞行棋和平开局允许不同阵营叠在同一格，
     * 必须能指定「走的是哪一颗」。一格一子的棋类恒为 0。
     *
     * <p>重复点同一个已选中的格子会在这一叠里轮换（选中那颗抬得更高，看得见选的是谁），
     * 绕完一圈再点才取消选中；单颗格子行为不变（点了就是取消选中）。
     */
    private int selIdx = 0;
    private final BoardHistory history = new BoardHistory();

    /**
     * 飞行棋的「和平开局」标志（false = 默认开局）。
     *
     * <p>和平：不同阵营落在同一格会堆叠共存，永不发生吃子；默认：异阵营整格被吃回机库。
     * 规则实例是全局单例（拿不到每块棋盘的状态），所以标志存在方块实体上、由 {@code handleClick}
     * 传给规则（{@link BoardGameLogic#onClick(int[], BoardGameLogic.Selection, int, int, boolean)}）。
     *
     * <p>持久化 key {@code flightMode}（0 默认 / 1 和平）。飞行棋的棋子编码本身向后兼容
     * （单架仍是 {@code 1..4}），所以<b>不需要</b>老存档迁移。
     */
    private boolean peaceful = false;

    /**
     * 这块棋盘的「胜利判定」开关：false = 不表演（{@code winCells} 的结果被忽略）。
     *
     * <p>同 {@link #peaceful}：规则实例是全局单例、拿不到每块棋盘的状态，所以存在方块实体上；
     * 判定发生在客户端（{@code ChessboardAnimTracker}），所以它要跟着 {@code getUpdateTag} 同步过去。
     * <b>一律默认关</b>，要在界面里打开；存盘 key {@code winFx}。
     */
    private boolean winFx = false;
    private boolean classicModel;

    public boolean classicModel() { return classicModel; }

    public boolean setClassicModel(boolean classic) {
        if (!gameLogic().supportsClassicModel()) return false;
        if (classicModel != classic) {
            classicModel = classic;
            notifyChange();
        }
        return true;
    }
    /**
     * 各槽位的皮肤（方块 ID，null = 未设 = 用模型自带贴图）。
     * 槽位含义见 {@link SkinData}：0 棋盘、1..6 各棋类阵营、7..10 飞行棋四队。
     */
    private final String[] skins = new String[SkinData.slotCount()];

    public ChessboardBlockEntity(BlockPos pos, BlockState state) {
        super(TYPE, pos, state);
    }

    // ── 逻辑 ──

    public BoardGameLogic gameLogic() {
        if (logic == null) {
            if (getBlockState().getBlock() instanceof ChessboardBlock cb) {
                logic = cb.getGameLogic(getBlockState());
                pieces = new int[logic.rows() * logic.cols()];
                logic.initBoard(pieces);
            }
        }
        return logic;
    }

    private int idx(int row, int col) {
        BoardGameLogic g = gameLogic();
        return row * g.cols() + col;
    }

    // ── 访问 ──

    public int[] pieces() { gameLogic(); return pieces; }
    public int selRow() { return selRow; }
    public int selCol() { return selCol; }
    /** 选中格里的第几颗（一格一子的棋类恒为 0） */
    public int selIdx() { return selIdx; }
    /** 飞行棋是否和平开局（false = 默认开局）；对别的棋类没有意义 */
    public boolean isPeaceful() { return peaceful; }

    /** 这块棋盘的胜利判定开关（界面上的按钮切的就是它） */
    public boolean winFx() { return winFx; }

    /** 切换胜利判定开关（服务端由菜单按钮调用），改完要同步给客户端 —— 判定在客户端做 */
    public void toggleWinFx() {
        winFx = !winFx;
        notifyChange();     // 存盘 + 推给客户端（判定在客户端做）
    }

    /** 某槽位的皮肤（null = 未设） */
    public String skin(int slot) { return skins[slot]; }
    public String[] skins() { return skins; }

    /**
     * 整体设置皮肤并同步（皮肤界面里槽位一变就调到这里，最迟下一 tick 生效）。
     *
     * <p>写进 NBT 前先过一遍 {@link SkinData#stateOf} 校验：客户端发上来的方块 ID 不可信，
     * 未知 ID / 空气 / 带方块实体的方块一律当成「未设」。
     */
    public void setSkins(List<String> incoming) {
        for (int i = 0; i < skins.length; i++) {
            String id = incoming != null && i < incoming.size() ? incoming.get(i) : null;
            skins[i] = SkinData.stateOf(id) != null ? id : null;
        }
        notifyChange();
    }

    // ── 点击 ──

    public void handleClick(int clickRow, int clickCol) {
        BoardGameLogic g = gameLogic();
        if (level != null && level.isClientSide()) return;
        // 点已经选中的那一格：如果是一叠（一格多颗），就轮换到下一颗 ——
        // 否则叠里队号不是最小的那些棋子永远点不到（旧实现的漏洞）。
        // 绕完一圈再点才真的取消选中；单颗格子照旧交给规则返回 Deselect，行为一个字不变。
        if (selRow == clickRow && selCol == clickCol) {
            int count = g.occupancy(pieces[idx(clickRow, clickCol)]);
            if (count > 1 && selIdx + 1 < count) {
                selIdx++;
                motion = motion.next();
                notifyChange();
                return;
            }
        }
        int[] before = pieces.clone(); // 悔棋快照（点击前的整盘）；只有真的走子/落子才入历史

        ClickResult r = g.onClick(pieces, new BoardGameLogic.Selection(selRow, selCol, selIdx),
                clickRow, clickCol, peaceful);
        BoardMotion nextMotion = null;
        switch (r) {
            case ClickResult.Select(int rw, int cl) -> { selRow = rw; selCol = cl; selIdx = 0; }
            case ClickResult.Deselect() -> { selRow = -1; selCol = -1; selIdx = 0; }
            // 掷骰：点数已由规则写进 pieces，不进历史（骰子不可悔）、不改选中
            case ClickResult.Roll() -> nextMotion = motion.roll(g instanceof DiceBoard dice ? dice.diceCell() : idx(clickRow, clickCol));
            case ClickResult.Move(int fr, int fc, int tr, int tc) -> {
                int source = idx(fr, fc);
                int layer = selIdx >= 0 && selIdx < g.occupancy(before[source]) ? selIdx : 0;
                nextMotion = motion.move(source, idx(tr, tc), g.pieceAt(before[source], layer));
                history.record(before, pieces);
                selRow = -1; selCol = -1; selIdx = 0;
            }
            case ClickResult.Place(int rw, int cl) -> history.record(before, pieces);
            case ClickResult.None() -> { return; }
            case ClickResult.Flip(int rw, int cl) -> {
                pieces[idx(rw, cl)] = g.onFlip(pieces[idx(rw, cl)]);
                selRow = -1; selCol = -1; selIdx = 0;
            }
        }
        motion = nextMotion != null ? nextMotion : motion.next();
        notifyChange();
        if (BoardEvents.hasListeners()) {
            switch (r) {
                case ClickResult.Move m -> publish(before, BoardEvent.Kind.MOVE, motion.from(), motion.to(), motion.piece(), "");
                case ClickResult.Place(int row, int col) -> publish(before, BoardEvent.Kind.PLACE, -1, idx(row,col), pieces[idx(row,col)], "");
                case ClickResult.Flip(int row, int col) -> publish(before, BoardEvent.Kind.FLIP, -1, idx(row,col), pieces[idx(row,col)], "");
                case ClickResult.Roll roll -> publish(before, BoardEvent.Kind.ROLL, -1, motion.to(),
                        g instanceof DiceBoard dice ? dice.faceOf(pieces[motion.to()]) : 0, "");
                default -> { }
            }
        }
    }

    public boolean undoMove() {
        gameLogic();
        int[] before = BoardEvents.hasListeners() ? pieces.clone() : null;
        if (!history.undo(pieces)) return false;
        gameLogic().onUndo();
        selRow = -1; selCol = -1; selIdx = 0;
        motion = motion.next();
        notifyChange();
        publish(before, BoardEvent.Kind.UNDO, -1, -1, 0, "");
        return true;
    }

    /** 导入代码。解析失败返回 false，且<b>棋盘保持原样</b>（不会像以前那样被乱码清盘） */
    public boolean importCode(String code) {
        BoardGameLogic g = gameLogic();
        int[] before = BoardEvents.hasListeners() ? pieces.clone() : null;
        if (!g.decodePieces(pieces, code)) return false;
        resetState();
        publish(before, BoardEvent.Kind.IMPORT, -1, -1, 0, "");
        return true;
    }

    /** 中国象棋暗棋开局：重置棋盘，类型随机打乱并盖上背面 */
    public void darkStart() { start("darkstart"); }

    /** 中国象棋全暗棋开局：重置棋盘，红黑双方棋子值和位置全部随机并盖上背面 */
    public void fullDarkStart() { start("fulldarkstart"); }

    /** 五子棋随机开局：先重置棋盘，再在随机空位放 3~10 个灰色障碍棋子 */
    public void randomStart() { start("randomstart"); }

    /** 默认开局（也是重置）：清掉和平标志 */
    public void resetBoard() { start("reset"); }

    /**
     * 飞行棋和平开局：重置棋盘并设为和平模式 —— 不同阵营落在同一格会堆叠共存，永不发生吃子。
     * 非飞行棋棋盘直接不动（和 darkStart/randomStart 一样按棋类自我筛）。
     */
    public void peacefulStart() { start("peacefulstart"); }

    /**
     * 统一的「按开局方式重开」。开局本身归棋类（{@link BoardGameLogic#startBoard}），
     * 这里只管：快照 → 调开局 → 处理结果（不支持就还原 / 清历史 / 落盘规则模式标志 / 清选中 / 刷新）。
     *
     * @return {@code false} = 这个棋类不支持这种开局（棋盘原样不动）
     */
    public boolean start(String mode) {
        BoardGameLogic g = gameLogic();
        int[] before = pieces.clone();
        List<int[]> staged = new ArrayList<>();
        BoardGameLogic.Start result = g.startBoard(pieces, mode, staged::add);
        if (result == BoardGameLogic.Start.UNSUPPORTED) {
            System.arraycopy(before, 0, pieces, 0, pieces.length);
            return false;
        }
        BoardSetups.apply(this, mode, pieces);
        history.clear();
        for (int[] rec : staged) history.stage(rec, pieces.length);   // 开局自带的历史增量（五子棋随机开局逐颗登记）
        peaceful = (result == BoardGameLogic.Start.FLAGGED);
        selRow = -1; selCol = -1; selIdx = 0;
        motion = motion.next();
        notifyChange();
        publish(before, "reset".equals(mode) ? BoardEvent.Kind.RESET : BoardEvent.Kind.START, -1, -1, 0, mode);
        return true;
    }

    private void publish(int[] before, BoardEvent.Kind kind, int from, int to, int value, String mode) {
        if (before == null || level == null || level.isClientSide() || !BoardEvents.hasListeners()) return;
        var source = new BoardEvent.Source(level.dimension().toString(), worldPosition.getX(), worldPosition.getY(),
                worldPosition.getZ(), BuiltInRegistries.BLOCK.getKey(getBlockState().getBlock()).toString());
        var event = BoardEvent.between(source, kind, before, pieces, from, to, value, mode);
        boolean captured = false;
        if (kind == BoardEvent.Kind.MOVE) {
            BoardGameLogic g = gameLogic();
            for (var change : event.changes()) {
                if (change.cell() == from) continue;
                int delta = g.occupancy(change.after()) - g.occupancy(change.before());
                if (delta < (change.cell() == to ? 1 : 0)) { captured = true; break; }
            }
        }
        BoardEvents.post(event);
        if (captured) BoardEvents.post(new BoardEvent(source, BoardEvent.Kind.CAPTURE, event.changes(), from, to, value, mode));
    }

    /** 清空选中与历史并通知同步（重置/导入/开局共用） */
    private void resetState() {
        history.clear();
        selRow = -1; selCol = -1; selIdx = 0;
        motion = motion.next();
        notifyChange();
    }

    private void notifyChange() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    private void writeBoard(BoardData.Output out, boolean persistent) {
        gameLogic();
        BoardData.write(out, pieces, new BoardData.Settings(selRow, selCol, selIdx, peaceful, winFx, classicModel),
                skins, persistent ? history : null);
    }

    private void readBoard(BoardData.Input in, boolean persistent, boolean resetMissing) {
        BoardGameLogic g = gameLogic();
        var settings = BoardData.read(in, pieces, skins, persistent ? history : null,
                SkinData::legacyMaterialSkin, resetMissing ? g::initBoard : null);
        for (int i = 0; i < skins.length; i++) skins[i] = SkinData.blankToNull(skins[i]);
        selRow = settings.row(); selCol = settings.col(); selIdx = settings.index();
        peaceful = settings.peaceful(); winFx = settings.winFx();
        classicModel = settings.classicModel() && g.supportsClassicModel();
    }

    private static BoardData.Input boardInput(ValueInput in) {
        return new BoardData.Input(in::getIntOr, key -> in.getIntArray(key).orElse(null),
                key -> in.getString(key).orElse(null));
    }

    /** 是否设过皮肤（决定棋盘掉落物要不要带皮肤数据） */
    private boolean hasSkin() {
        for (String s : skins) {
            if (s != null) return true;
        }
        return false;
    }

    @Override
    protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        writeBoard(new BoardData.Output(out::putInt, out::putIntArray, out::putString), true);
    }

    @Override
    protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        readBoard(boardInput(in), true, true);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider reg) {
        CompoundTag tag = super.getUpdateTag(reg);
        var out = new BoardData.Output(tag::putInt, tag::putIntArray, tag::putString);
        writeBoard(out, false);
        motion.write(out);
        return tag;
    }

    @Override
    public void handleUpdateTag(ValueInput in) {
        // 同步标签由本实体解析一次，不经 loadAdditional 恢复世界历史。
        var data = boardInput(in);
        readBoard(data, false, false);
        motion = BoardMotion.read(data, !receivedBaseline);
        receivedBaseline = true;
        if (level != null && level.isClientSide()) clientDataHook.accept(this);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public void onDataPacket(Connection net, ValueInput in) {
        if (level != null && level.isClientSide()) handleUpdateTag(in);
    }

    // ── 物品组件 ──
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        gameLogic();
        int[] init = new int[pieces.length];
        gameLogic().initBoard(init);
        // 皮肤 / 和平标志也算「数据」：只设了皮肤或只切了和平开局、还没落子的棋盘，
        // 挖掉后也得带着走 —— 否则玩家会发现「和平开局后一步没走，挖起来再放下就变回默认开局了」
        boolean hasProgress = hasSkin() || peaceful || winFx || classicModel
                || !Arrays.equals(pieces, init) || !history.isEmpty();
        if (!hasProgress) return;

        CompoundTag tag = new CompoundTag();
        writeBoard(new BoardData.Output(tag::putInt, tag::putIntArray, tag::putString), true);
        builder.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter input) {
        super.applyImplicitComponents(input);
        CompoundTag tag = input.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        if (tag.isEmpty()) return;
        readBoard(new BoardData.Input((key, fallback) -> tag.getInt(key).orElse(fallback),
                key -> tag.getIntArray(key).orElse(null), key -> tag.getString(key).orElse(null)), true, false);
    }
}

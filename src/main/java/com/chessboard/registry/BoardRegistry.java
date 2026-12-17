package com.chessboard.registry;

import com.chessboard.api.registry.BoardDefinition;
import com.chessboard.block.ChessboardBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** NeoForge 桥接层。注册表由模组入口持有，扩展方只需在构造阶段登记一次。 */
public final class BoardRegistry {
    public record Entry(BoardDefinition definition, DeferredBlock<ChessboardBlock> block, DeferredItem<BlockItem> item) {}

    private final List<Entry> entries = new ArrayList<>();
    private boolean frozen;

    /**
     * 在模组构造阶段传入扩展模组自己的同命名空间 Blocks 和 Items；调用方负责把二者挂到自己的 mod 总线。
     * 不提前解引用 DeferredHolder。附属模组仍需提供模型、翻译、配方等资源。
     */
    public synchronized Entry register(DeferredRegister.Blocks blocks, DeferredRegister.Items items, BoardDefinition definition) {
        if (frozen) throw new IllegalStateException("Board registration has closed: " + definition.path());
        DeferredBlock<ChessboardBlock> block = blocks.registerBlock(definition.path(),
                p -> new ChessboardBlock(p, definition.framed(), definition.frameless()),
                p -> p.mapColor(MapColor.WOOD).strength(2f, 3f).sound(SoundType.WOOD).noOcclusion());
        Entry entry = new Entry(definition, block, items.registerSimpleBlockItem(block));
        entries.add(entry);
        return entry;
    }

    /** 在方块实体注册阶段调用，此时所有模组的方块均已就绪。 */
    public synchronized Set<Block> freezeBlocks() {
        Set<Block> result = new LinkedHashSet<>();
        for (Entry entry : entries) result.add(entry.block().get());
        frozen = true;
        return Set.copyOf(result);
    }

    public synchronized List<Entry> entries() { return List.copyOf(entries); }
}

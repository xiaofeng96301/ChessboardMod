package com.chessboard.api.registry;

import com.chessboard.api.BoardGameLogic;
import java.util.Objects;

/** 棋盘的稳定定义。path 是调用方模组命名空间内的注册路径；两个布局共享棋局格式。 */
public record BoardDefinition(String path, BoardGameLogic framed, BoardGameLogic frameless) {
    public BoardDefinition {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(framed, "framed");
        Objects.requireNonNull(frameless, "frameless");
        if (!path.matches("[a-z0-9_./-]+")) throw new IllegalArgumentException("Invalid board path: " + path);
        if (framed.rows() <= 0 || framed.cols() <= 0 || framed.rows() != frameless.rows()
                || framed.cols() != frameless.cols() || !framed.codePrefix().equals(frameless.codePrefix())) {
            throw new IllegalArgumentException("Incompatible board layouts: " + path);
        }
        // 容器按钮传递动作序号，匹配命令序列即可，显示文案可以不同。
        var actions = framed.startActions().stream().map(BoardGameLogic.StartAction::command).toList();
        var other = frameless.startActions().stream().map(BoardGameLogic.StartAction::command).toList();
        if (!actions.equals(other) || actions.stream().anyMatch(s -> s == null || s.isBlank())
                || actions.stream().distinct().count() != actions.size()) {
            throw new IllegalArgumentException("Incompatible or duplicate start actions: " + path);
        }
    }
}

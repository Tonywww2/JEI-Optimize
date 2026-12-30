# [JET] Just Enough Threads

## 简介

将 JEI 的部分启动工作移至后台，分批构建物品和流体的搜索索引，减少进入世界时的卡顿。

## 模组介绍

Just Enough Threads（简称 JET）是 [JEI物品管理器](https://www.mcmod.cn/class/459.html) 的优化模组，仅需在客户端安装。

默认情况下，JET 在后台启动 JEI，保留原有的插件加载顺序。进入世界后，客户端会分批构建物品和流体的搜索索引。

打开物品栏即可查看索引构建进度。在此期间，玩家仍可整理物品，JEI 的搜索和配方查询功能暂不可用。索引构建完成后，JEI 侧栏会自动显示。若中途退出世界，JET 会取消本次加载任务。

JET 还会精简 JEI 自动生成的铁砧和砂轮配方示例。例如，某种附魔可用于多类物品时，默认最多选取其中三类作为示例。此设置只影响 JEI 的展示，不改变游戏中的附魔规则。

各项优化可在 `config/justenoughthreads-client.toml` 中单独调整。将 `[general]` 下的 `enabled` 设为 `false` 可关闭全部优化。

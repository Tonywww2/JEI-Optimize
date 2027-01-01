# JEI P0–P2 本轮实现和离线对照

[目标与上轮实机数据](nextgen-targets.md) · [本轮基线](audit-p012/final-before.txt) · [本轮候选](audit-p012/final-after.txt) · [Rust 增量收益模型](rust-megapacks.md) · [跨整合包启动与平滑发布](pack-aware-startup.md) · [SDBF 约 10 秒专项](sdbf-10s-design.md)

本轮完成三版本打包和轻量功能验证。已测到名称索引可以提前完成一部分工作，配方注册临时分配减少。配方写入样本耗时略升，无法据此认定整个 JEI 加载更快或进程 CPU 更低。ATM9 历史跨启动差异仍待定位。未启动游戏客户端、专服或堆转储，未在本地测试 Mystic’s。

## 改动与边界

- **P0 帧调度**。26.1.2 在实际调用限帧器的 `renderFrame(Z)V` 处消费空闲预算，保留 `runTick` 的帧起点。渲染专用帧、无效帧率上限和不适合在此运行的任务不能消耗这段预算。诊断区分进入限帧点、合格帧和实际有余量的帧。
- **P0 查询一致性**。新增可选日志，记录 `iron` 的物品 ID、数量和出现次数，以及 Forge 上铁锭 OUTPUT 配方的分类、注册 ID 和次数。无法提供注册 ID 的包装配方只记录类型，仍需结合完整栈摘要、顺序和注册输入核对。上轮 ATM9 的 2,251 → 2,252 和 971 → 960 两组差异没有重现结论。
- **P1 注册与搜索重叠**。在客户端线程分片处理已有翻译和注册名，实际文本和语言环境一致才复用。旧版 JEI 名称树可提前插入部分名称，未绑定的名称不会返回。动态名称、别名和提示文本保留实时计算，现代 JEI 和第三方存储不替换名称树。预处理有时间和容量上限，实际收益取决于注册期间可用的空闲时间。
- **P1 KubeJS**。NeoForge 26.1.2 的已验证实现可按单一确定物品筛选隐藏候选。正则、自定义谓词、集合变化和不匹配的版本使用原逻辑。不能据此预估 ATM11 里的全部隐藏规则都能加速。
- **P2 配方注册**。共享反向索引单条关联直接保存，第二条才分配列表，压缩前检查成本。原版物品分组仅复用身份和名称计算。MineColonies 缩小稳定列表的候选范围，继续检查可变物品栈。GTCEu 顺序批次使用快照。Create 仅在已知字节码和普通烹饪原料满足条件时排除不可能的匹配，保留未知项顺序。检测到 OneEnoughItem 替换缓存时关闭该优化。

## 基本功能检查

Forge 1.20.1、NeoForge 1.21.1 和 NeoForge 26.1.2 的 FI R1–R5、JEI 接口、配方生命周期、搜索后端、队列和启动线程检查均通过。每个版本的搜索后端与原生子串逻辑比较 1,060 次。对应 JEI 为 15.20.0.116、19.76.1.484、29.43.0.106。还核对了 Create 6.0.6、KubeJS Forge 2001.6.5-build.16、NeoForge 26.1.2-8.0.6 的接口。加入 OneEnoughItem 兼容保护后已重新打包并复核三个版本的接口。

[轻量检查程序](../scripts/JeiRegistrationProbe.java)对照 JEI 15.20 原生配方表，逐项检查对象身份、重复次数、顺序、压缩及后追加。名称结果与逐条 `String.contains` 比较。两组都命中 iron 155、plate 75、ingot 56、diamond 80，iron ingot 和未绑定占位名称均为 0。全量枚举一致。这些检查只覆盖所选名称和模拟配方输入，不能替代全包搜索和 OUTPUT 反查。

## 同输入性能对照

每组一个独立 JDK 17.0.5 进程，`-Xms96m -Xmx320m -XX:ActiveProcessorCount=2`，短预热后取三次进程内采样中位数。分配量是测量线程累计分配字节数，不表示存活堆或进程峰值。正数表示耗时或分配增加。

| 阶段 | 基线 ms | 候选 ms | 耗时变化 | 基线分配 B | 候选分配 B | 分配变化 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 名称索引，注册后剩余 | 79.864 | 52.880 | −33.8% | — | — | — |
| 名称索引，含预填 | 79.866 | 76.550 | −4.2% | 59,717,400 | 58,522,272 | −2.0% |
| 配方写入，List | 5.121 | 5.404 | +5.5% | 5,120,832 | 4,531,016 | −11.5% |
| 配方写入，HashSet | 4.030 | 4.452 | +10.5% | 3,908,416 | 3,318,600 | −15.1% |
| HashSet 写入及压缩 | 5.439 | 5.559 | +2.2% | 6,067,896 | 5,387,896 | −11.2% |
| 有序分批 | 0.270 | 0.280 | +3.7% | 224,560 | 224,608 | +48 B |

名称索引约 23.67 ms 工作移至注册期间。整棵树合计只节省 3.32 ms。两行存在包含关系，配方写入和含压缩耗时也不能相加。配方和批次四行的线程 CPU 计数在当前计时粒度下两组相同，名称部分未采集 CPU。各组只有一次独立进程，亚毫秒差值不足以判定稳定回退或加速。

### 输入与复核方式

- 32,768 个模拟配方，List 共 196,608 条关联，按 JEI 15.20 的 HashSet 去重后 155,648 条。另以 55,936 个顺序整数检查 GTCEu 分批。未运行实际配方生成器。
- 从现有 ATM9 副本的 AllTheOres、Botania、Create、GTCEu、Immersive Engineering、Mekanism、MineColonies、Thermal 和 Chipped 的 en_us 语言文件提取 11,348 条物品与方块名称，11,083 个不同文本。保留 2–64 个可打印 ASCII 字符，转小写后按长度和字典序排序。候选预填前 4,096 条，并插入一个未绑定的测试名称。这是固定的可命中样本，实际命中率未知。
- 输入为本地 `build/p012-next/names.txt`，SHA-256 为 `9FA80AE9288538B8B154103DA4AF0DF091AAC8797B1742DF197FB0924DBD6BE8`。用候选 JAR、JEI 15.20.0.116、fastutil 8.5.9 和 Guava 31.1-jre 作类路径，`javac -proc:none --release 17` 编译检查程序。分别以基线和候选 JAR 运行 `com.tonywww.jeioptimize.core.recipe.client.JeiRegistrationProbe`，唯一参数为输入文件路径。
- 轻量对照使用的候选 SHA-256 为 `4CE81E61A14F42B419B6DEC081F98F31412A4A45CFD022808C5758E996951D24`。之后只调整了 Create 的 OneEnoughItem 兼容选择，检查程序不加载此选择器，未重复跑分。

## 首批整合包验证准备

状态为候选就绪、等待实机调度许可。所有路径相对于 `D:/EX-Migrated/ForgeDev/JEI-Optimize/`。本轮沿用 0.15.2，按下表 SHA-256 区分文件。表中三个构建节点的候选已归档到 `build/pack-aware/baseline`，后续构建见[跨包验证记录](pack-aware-results.md)。

| 用途 | 相对路径 | SHA-256 |
| --- | --- | --- |
| ATM9 原始基线 | `build/p012-next/baseline/justenoughthreads-0.15.2+1.20.1.jar` | `0285AA8339B71187CC568CA039FF5083A039F7D75A49B0EAB7784B57B8FD4CFF` |
| ATM9 A，诊断基线 | `build/p012-next/control-trace/justenoughthreads-0.15.2+1.20.1.jar` | `6B88FADA6B5FA0937524B23236BF65C45358223C5FCCF43D32DD2E27D58D3BB9` |
| ATM9 B，候选 | `build/pack-aware/baseline/justenoughthreads-0.15.2+1.20.1.jar` | `38EB68E5CA33963F567E06E2A02FE1C28E418ABE8C727EFC8DCF95058EB26980` |
| 1.21.1 候选 | `build/pack-aware/baseline/justenoughthreads-0.15.2+1.21.1.jar` | `DD2E03FD4B544BA5B89DA8816EEF2EB0C9CAB087841D5C36D0FBF9D41DDAA7D9` |
| 26.1.2 候选 | `build/pack-aware/baseline/justenoughthreads-0.15.2+26.1.2.jar` | `14EE80ED94E7EE99147BA573C46DE15A057A2278DB4EFBAF2F3627E2E8711EBD` |

1. 仅先安排 ATM9 1.20.1 / JEI 15.20.0.116 一组串行 A/B。诊断基线已逐项比对 JAR 内容，只有 `JeiOptBenchmark.class` 和 `RecipeFocusCheck.class` 两个诊断类不同，未改动冻结的基线。两边均使用 `-Djet.benchmark=true -Djet.benchmark.profile=true -Djet.benchmark.traceIron=true -Djet.benchmark.focus=minecraft:iron_ingot`，不启用堆转储。
2. 仅以 `build/nextgen/atm9-after` 为模板，拟用 `F:/QA/JET-NEXTGEN/atm9-p012/{A,B}` 隔离存档、配置和日志。两组使用相同原始存档快照和初始缓存。堆 2–10 GiB，预计峰值 13–16 GiB，预留 18 GiB RAM、约 4 GiB 可写增量磁盘和 15–20 分钟。预算假设已有整合包只读资源可复用，未创建测试目录。
3. 两边须成功显示侧栏、完成查询和反查，无新增异常。先比较注册输入和配方关联数，再核对 ID、数量、角色、顺序、完整栈摘要和重复次数。同输入出现差异即不通过，输入不同则保留明细继续定位。只在功能可比时报告侧栏时间、首查、帧时长和进程 CPU。
4. 后续按需验证 ATM11 的限帧触发、空闲预算与 KubeJS，再核对 SDBF。Mystic’s 只在云端执行，先隔离 JEAsync 的影响。目前无可运行该整合包的云端实例。

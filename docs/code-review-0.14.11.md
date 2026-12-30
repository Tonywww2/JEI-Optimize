# Just Enough Threads 0.14.11 代码审查

2026-12-12 · 工作区基于 `3b6d81e`，含尚未提交的 0.14.11 修改。

> 本文记录改动前的代码与测量结果，行号对应审查时的快照。已实施的修改和复测结果见[实施与验证记录](implementation-0.14.11.md)。

**建议优先修复构建中重载资源造成的缓存不一致。** 随后处理预热任务取消和酿造索引释放。三项都有可重复的验证方法。性能优化方面，先统计重复的可见性判断和单个搜索存储的最长耗时，再调整每 tick 调度。

## 1. 已复现的正确性和生命周期问题

### 1.1 高优先级 · 索引构建中重载资源后，JEI 的两份数据可能不一致

Forge 1.20.1、JEI 15.74.0.228、MezzConfig 0.6.10。使用相同的测试世界副本和 3,944 个条目，关闭实验性 tooltip 索引，每 tick 预算设为 1 ms 以延长复现窗口。每组独立启动一次，约完成 10% 时触发客户端资源重载。统计时按 `elementSearch.getAllIngredients()` 返回的元素逐个查询 `elementInfoCache.containsKey`。

| 实验 | 发布后搜索条目 | 缓存条目 | 搜索中有、缓存中缺失 | 资源修订号 |
|---|---:|---:|---:|---:|
| 正常启动 | 3,944 | 3,944 | 0 | 0 |
| 构建中重载资源 | 3,944 | 908 | **3,036** | 0 |
| 同样重载，测试探针在完成后调用 `resourcesChanged()` | 3,944 | 3,944 | 0 | 1 |

第二组开始重载时已录入 410 个条目。JEI 重建时进度达到 908 个。第三组重载期间也曾降到 894 个，最后恢复。三组都报告 JEI 启动成功。**缺口指元素信息缓存，不能据此断言侧栏少了 3,036 件物品。** 后续别名、脏索引刷新和重排序均会读取这份缓存。

- [JeiOptMixinPlugin.java](../src/main/java/com/tonywww/jeioptimize/platform/jei/selection/JeiOptMixinPlugin.java) 和 [TooltipResourceReloadMixin.java](../src/main/java/com/tonywww/jeioptimize/platform/mixin/TooltipResourceReloadMixin.java) 都用默认关闭的 `tooltipSearchIndex` 控制资源修订号。
- JEI 的 `ResourceReloadHandler` 在注册 GUI 时已经可用。该版本 `IngredientFilter.rebuildItemFilter()` 从当时搜索里的元素重建列表，清空并回填信息缓存，随后替换搜索实例。
- [JeiOptFilterBootstrap.java](../src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptFilterBootstrap.java) 继续向原实例添加条目，完成后将它重新发布。同语言重载时，资源修订号和语言均未变化，修复缓存的 `rebuild.run()` 被跳过。原生工厂路径也依赖修订号，需要单独验证。

**建议**　所有分批索引路径都跟踪重载。先复用现有的版本号检查，在客户端线程用完整集合重建。进一步优化时合并同一代内的多次重载，避免先对半成品重建再同步重建全量。保留 JEI 的界面刷新和断线取消语义。第三组只是验证修复方向，刷新存储和发布两条日志相隔约 165 ms，不能把同步重建当成无成本操作。

**验收**　覆盖同语言重载、切换语言、连续重载、重载中退出、重新进服。对比完整条目集合、缓存键、别名搜索、排序及旧世代回调。至少各测一个直接构造和工厂构造的 JEI 版本。

### 1.2 高优先级 · 实验性配方预热取消后可能阻塞下一次启动

[VanillaRecipeWarmup.java](../src/main/java/com/tonywww/jeioptimize/core/recipe/client/VanillaRecipeWarmup.java) 创建的子任务只保存在局部列表中，随后调用 `allOf(...).join()`。[JeiOptExecutors.java](../src/main/java/com/tonywww/jeioptimize/core/runtime/client/JeiOptExecutors.java) 关闭线程池时调用 `shutdownNow()`，不会自动完成被移出队列的 CompletableFuture。启动线程的 `join()` 无法靠中断退出。

独立测试使用项目真实执行器，限制为一个工作线程，先占用它，再提交一个排队任务。取消启动并关闭线程池后，运行中任务已结束，排队任务和 `allOf` 均未完成，后继启动在 450 ms 观察期内没有执行。手动取消排队 future 后，后继启动立即获得执行机会。该测试复现的是调度条件，未在真实整合包中观察到死锁。`parallelVanillaRecipes` 默认关闭。

**建议**　让任务归属明确的启动世代，提交前后检查取消，停止时显式取消全部未完成 future。后台启动用可中断等待，客户端线程避免阻塞等待可能依赖自身的插件。测试覆盖退出时有排队任务、工作线程数变化及快速重连。

### 1.3 中优先级 · 酿造索引跨世界持有旧数据

[BrewingRecipeIndex.java](../src/main/java/com/tonywww/jeioptimize/core/recipe/client/BrewingRecipeIndex.java) 静态持有 [GenerationAwareRecipeIndex.java](../src/main/java/com/tonywww/jeioptimize/core/recipe/GenerationAwareRecipeIndex.java)。它保存原集合和索引，直到下一次 `prepare` 才切换世代。[JeiOptStartupDriver.clearRuntimeWork](../src/main/java/com/tonywww/jeioptimize/platform/jei/client/JeiOptStartupDriver.java) 没有清空它。

用 10,000 个测试对象填充真实索引，调用项目的 `onJeiStopping()` 后，世代已经变化，原集合仍可达，映射仍有 10,000 项。下一次用空集合准备索引后归零。这是上一代对象延迟释放的证据，不能据此估算实际堆占用或认定逐次无限增长。

**建议**　提供按世代清理的方法，断线和切换世界时同时释放集合引用、映射和状态。大映射如需释放底层桶数组，应更换容器。检查并阻止已取消任务重新填充索引。同步检查 Productive Trees 单个工具原料和取消后尚未报告的注册计数。

## 2. 性能收益与风险

| 建议顺序 | 观察依据 | 建议与验收条件 |
|---|---|---|
| 1. 缩短索引收尾等待 | [原生存储](../src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptFilterBootstrap.java)和[直接构造存储](../src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptFilterBootstrap.java)每个 tick 各自最多处理一个存储。独立测试中 7 个轻量存储需要 7 次队列排空。用户日志中 7 个存储合计 12 ms，最慢 7 ms | 逐个检查剩余预算，先限制每 tick 最多处理 2 个小存储。20 TPS 时从 7 次降到 4 次，理想节省约 150 ms。原日志索引总耗时 34.76 秒，这项收益有限。开发对照组单个存储曾耗时 334 ms，必须同时看最长帧和 P95/P99，不能简单全量合并。 |
| 2. 避免重复可见性判断 | 对 JEI 15.74.0.228、19.70.0.468、29.43.0.107 的构造器反汇编，均发现 `updateHiddenState`。JET 的 [AsyncIngredientFilterBuilder](../src/main/java/com/tonywww/jeioptimize/core/index/client/AsyncIngredientFilterBuilder.java) 在添加时又调用一次 | 先记录每条目的实际判断次数、耗时和状态变化。只有已验证构造器、可见性条件稳定时才消除重复调用。保留运行时隐藏、插件移除物品和重载后的更新。未测得整包加速比例。 |
| 3. 降低菜单模拟分配 | [MenuUpdateSuppressor](../src/main/java/com/tonywww/jeioptimize/core/recipe/MenuUpdateSuppressor.java) 每次最外层关闭时移除 ThreadLocal。JDK 17 测试每轮 100,000 次进入、检查、关闭，后两轮约 168 字节/次 | 试用只存前一层和所属菜单的作用域节点，或复用清空的栈。保持嵌套、异常退出和同一菜单的身份判断。验证铁砧、砂轮结果及真实分配量。 |
| 4. 代表项足够后停止遍历 | [ParallelRepresentativeSelector](../src/main/java/com/tonywww/jeioptimize/core/recipe/ParallelRepresentativeSelector.java) 在已选满时继续计算键。合成输入 50,000 项、上限 16、前 16 项都属不同族，实际计算了 50,000 次 | 仅在有效键、严格限额路径中提前退出。不要改变空键放行、首项顺序、输入输出配对。主要影响默认关闭的激进压缩。 |
| 5. 减少插件调用的固定开销 | 原日志中启动线程有 1,488 条插件开始计时记录。路由、看门狗、上下文和可选计时都可能取 UID，字体检测也会在不需要测量的阶段调用 | 每次回调只解析一次 UID，按阶段延迟检查字体，仅首次采样时分配统计图。保留线程上下文和慢插件报警。不要跨线程缓存插件实例。 |

## 3. 各模块审查记录

范围为三个构建目标共享的 165 个 Java 源文件，共 16,564 行，另查 Stonecutter 生成差异、资源、测试与构建脚本。下表按职责归类。除上文标明的实验外，其余为代码审查结论或建议，不代表所有外部模组组合都已运行。

| 模块 | 审查结论与下一步 |
|---|---|
| 入口和兼容性判断 | `JeiOptMixinPlugin` 集中了 2,647 行逻辑。保留按字节码能力选择实现的设计，按搜索、配方、界面拆分判断。早期配置目前每个键首次读取都遍历整个 TOML，且忽略节名。建议一次读取、按节解析。检查完整 ASM ClassNode 在探测结束后的保留期，再决定是否只保留判断结果。 |
| config | `parallelThreshold` 被捕获并打印，生产代码没有用它决定是否并行。预热使用固定 256，实际线程池配置在普通启动中晚于预热。应统一阈值语义或标记停用。`asyncIngredientFilter` 和 `deferredIngredientFilter` 以 OR 判断，只关闭一个仍会分批。建议提供单一有效值和清晰日志，保持旧配置兼容。已有明确停用说明的预热旧键不计为缺陷。 |
| runtime | 保留单启动线程、世代检查和发布前等待。同步启动也会建立 `startupTiming`，但正常同步发布绕过 `runtimePublished()`。独立测试中未发布状态连续统计了 100 次 tick。计时应只在实际异步启动时建立，并在成功、取消、失败路径统一收尾。取消 future 可能同步触发完成回调，后续可将取消动作移出持锁区。 |
| index 和 snapshot | `IngredientFilterFactoryMixin` 与 `IngredientFilterModernMixin` 跨构造器共用一个静态 `pending`，嵌套构造或构造异常可能串用数据。优先采用直接构造路径已有的实例字段。原生构建失败、资源变化、连接切换均需独立测试。保留只将不可变字符串送往工作线程的边界。 |
| 实验性 tooltip 索引 | `TooltipSnapshotProducer` 已计算批次估算字节和字符数，`Batch` 构造时又遍历两次，可复用计数。流水线空闲时允许单个超大批次独占进入，测试中 3 MiB 预算接收了估重 4,194,480 字节的批次。现有测试明确允许此行为，属于软上限。可增加超大输入计数或按单条回退，避免无限重试。参考索引有 4,096 元素等上限，且默认关闭。 |
| instrumentation 和注册统计 | 计数建议绑定世代，处理启动失败后统计混入下次运行。看门狗当前在锁内取栈，可将采样移到锁外并复核当前调用身份。`JeiRuntimeGeneration.parse` 对合成版本 `15.74.0.228+202612120000` 抛出 `NumberFormatException`。版本诊断应忽略构建元数据或返回 UNKNOWN，避免日志分类打断启动。 |
| content | 创造标签页和匠魂原料过滤会改变可搜索内容，维持显式启用。可以在配置快照中预解析命名空间和标签 ID。匹配时若无元素被删除，优先返回原列表，避免无结果的复制。 |
| recipe | 酿造缓存、预热和菜单见前文。保留输入输出配对和首项顺序。铁砧、砂轮、燃料压缩需补正常、重复、空配方和异常模拟测试。只在完全稳定的键上复用代表项结果。 |
| mixin 和 accessor | 保留当前插件参数包装和计时结束后等待的兼容回退。将计时结束位置、客户端线程归属、后续插件读取顺序放在同一项集成测试中。对通过 HEAD/RETURN 或 ThreadLocal 配对的燃料、计时和构造状态，补抛异常后清理测试。检查 `delayCompact` 是否同一管理器重复入队，再考虑按世代合并。 |
| ui、输入和渲染 | 加载状态隐藏后可复用不可变快照，先测每帧开销。旧布局缓存上限 512，`tick()` 遍历全部已缓存布局，建议对比只更新可见页和回到旧页时刷新。旧版大分类跳过书签和可合成排序已写在 README，属于已知取舍。懒布局的错误配方隐藏逻辑也应与原版对照。 |

### 第三方集成与配方语义

| 集成 | 需要保护的行为 | 优化或验证建议 |
|---|---|---|
| Mekanism、Thermal、Generator Galore、Iron Furnaces | 原料数量、容器、流体元数据、自定义原料条件和输出均要保留 | 将每个配方循环中的反射查找移至批次或按类缓存，缺失的方法也缓存。Mekanism 创建合并原料时存在传入固定数量 1 的分支，需先证明输入都为 1。对于无法证明可展开的原料，保留原配方。 |
| Tinkers、Embers、Iron’s Spells | 铸造输入与产出、上层原料、卷轴与等级之间有对应关系 | 用相同 JEI UID 但数量或组件不同的样例检查是否误合并。缓存卷轴工厂及元组构造器。明确区分“覆盖每个物品和变体”与“覆盖全部组合”。 |
| Celestial Forge、SFM、Productive Trees | 同一世界也可能发生标签或数据变化 | 前者输入池目前比较来源对象和大小，无法检测原集合等长替换。SFM 四组显示列表和工具原料应在相关数据重载时失效，测试多个不同标签和多个布局。 |
| GTCEu、MineColonies、Ultimate Car | 配方顺序、工具分类及各槽位替代项必须准确 | GTCEu 大列表已按 8,192 分批，保持迭代器路径，避免在 `DeferredCopyList.get(i)` 上做下标循环。检查分批中途失败。MineColonies 复用同一个可变栈时应核对内容变化。车辆布局补每个槽位的覆盖测试。 |
| ALI、JEED、Sophisticated Storage、主线程插件规则 | 主线程等待、未发布时点击、重复子类型以及插件操作原料的线程边界 | 保留局部保护和失败回退。测试超时、未就绪点击、退出重进以及运行时增删原料。不要用全局吞异常或将整个配方阶段并行化来消除日志。 |

## 4. 构建、验证及发布

- 标准 `gradlew.bat build` 通过，三目标合计 44 个测试任务输出通过。正式 JAR 中 1.20.1、1.21.1、26.1.2 分别有 87、87、82 个 Mixin 配置项，均可找到对应类，未发现重复条目。中英语言键一致。正式包未包含审查探针。
- 额外测试必须按 Minecraft 版本使用相应的编译目标。此前核验的 10 个匹配版本通过。JEI 15.20.0.111 的旧网格回调缺少 `isActive()`，现有断言将全部 15.20 构建视为同形。建议为该版本明确验证安全退回，不要放宽所有构建的匹配条件。
- `scripts/test-jei-compat.ps1` 对本次三组都报告启动成功。建议增加可选的索引一致性断言，覆盖缓存键集合、后续搜索、断线取消和重复进服。为配方模块增加真实样例和纯逻辑测试，减少只验证描述符的盲区。
- 通过 `publishAllVersions --dry-run -Ppublish.dryRun=true` 核对依赖，上传任务图没有包含 `check` 或 `tooltipTest`。建议所有目标通过检查后才允许任意一个实际上传任务执行，避免某个目标先发布。默认 Changelog 读取整份文件，可按当前版本标题截取。Forge 的 `mods.toml` 未像两个 NeoForge 目标一样声明 JEI 客户端依赖，应结合支持范围统一元数据。未执行发布。

## 5. 验收顺序

1. 先覆盖资源重载的三组对照，再修复版本标记和完整索引的发布。将所有搜索条目都有对应信息作为必要条件。
2. 修复预热与关闭协议、释放跨世界缓存。用可控线程屏障测试队列中断，用反复进退世界和堆引用路径检查残留。
3. 一次只改一个性能热点。同一整合包预热后至少重复三次，记录世界进入至侧栏可用的时间、单次最慢存储、tick P95/P99、分配量和搜索结果差异。每 tick 1 ms 的复现数据不用于预测默认 10 ms 配置的收益。

测试使用隔离的 Forge 开发世界和选定模组，未改动原实例。两套 NeoForge 进行源码、构建和既有测试核对，尚未复跑本次专门的资源重载场景。临时诊断源码与日志在本地 `build/review-01411/`，其中 `control`、`reload`、`revision` 为三组客户端目录，`probe-final.log` 为独立测试记录。该目录不随 Git 提交，可由构建清理。

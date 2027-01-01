# JET 启动流程复核与局部性能对照

[交互流程图](jet-startup-map.html) · [上一轮基线](pack-aware-results.md) · [历史路径摘录](audit-overlap/previous-paths.txt) · [验证记录](audit-overlap/checks.txt) · [对照原始输出](audit-overlap/comparison.txt)

**当前证据支持减少部分临时分配，并将两段建表工作移出客户端线程。SDBF 完整可用约 10 秒和发布无卡顿仍未验证。** 本轮只做离线构建、接口检查及同输入小样本对照。没有运行客户端、专服或 Mystic’s。

## 从流程图找到的限制

| 观察位置 | 上一批实际路径 | 本轮处理 |
| --- | --- | --- |
| S5 → S6，SDBF | 28,357 项，Direct 构建至发布 20.244 s，刷新队列数为 0。该时段包含分片等待、可见性、提示和其他工作 | 直接在 JECharacters 的树写入处隔离计算。保留每项实际回调与删除记录。实验默认关闭 |
| S7 → S9，ATM11 | 原生索引三次封存共 115 ms，最长一次 73 ms。大构建器的单次调用无法再靠缩短 tick 预算切开 | 让一个后台线程依次封存已移交的构建器，客户端接收完整结果并补写后续新增项 |
| F5a → F7，ATM11 | 本地 RecipeViewer.js 第 62–77 行有 16 种染色规则和可选的 5 条 mekmm 正则。配方移除与动态提供者另有开销 | 对可证明不匹配的 ID 提前返回。保留完整遍历与其余原谓词。分别计时完整物品扫描和配方移除 |
| R6 → R7，较新 JEI | 每次配方角色归并先建临时 UID 表，随后才更新长期索引。真实单键比例尚缺 | 首个稳定键保存在行内。出现其他引用时按原序建表。实际 UID、供应者、长期索引和查询接口均保留 |
| ATM9，JEI 15.20 | 原生过滤构建 42.295 s，保留的构建器数为 0，临时角色表结构也不同 | 本轮两条新版 JEI 优化均不命中。优先解决 iron 查询和铁锭 OUTPUT 差异，再判断旧版搜索和生成器成本 |

各阶段有重叠。历史 SDBF 43.84 s 是到非空侧栏的计时，无法用上表局部时间直接相减得到完整可用时间。即便把历史三次封存的客户端开销全部移走，ATM11 的量级也仅约 0.115 s，主要价值是减少单帧阻塞。历史 KubeJS 之后还有一帧 199.71 ms，需单独看同帧多个插件的累积。

## 轻量对照

[检查程序](../scripts/OverlapPassProbe.java)在同一个 JVM 内交替运行原算法和候选算法，预热两轮、测三轮，取每列中位数。每轮比对有序匹配结果、临时表遍历摘要或查询结果。两种后台路径都用同一个单线程执行器。程序等待任务结束以得到全程时间，生产代码会在后续 tick 继续。调用线程一列为全程减去测试程序显式等待的时长，包含调度和抢占，不能当作 CPU 时间。分配只统计调用线程。

| 输入 | 全程 ms，原 → 新 | 调用线程 ms，原 → 新 | 调用线程分配 B，原 → 新 |
| --- | ---: | ---: | ---: |
| 16 条染色正则 × 10,000 个合成 ID | 26.186 → 5.445 | 26.186 → 5.445 | 32,205,064 → 77,640 |
| 10,000 个临时 UID 行 | 2.841 → 1.562 | 2.841 → 1.562 | 3,840,064 → 1,400,064 |
| JEI 29.43 原生封存，11,348 个名称 | 18.238 → 13.941 | 18.238 → 0.054 | 12,015,112 → 184 |
| JECharacters 5.1.0，2,053 次插入 | 6.872 → 4.219 | 6.872 → 0.586 | 2,004,256 → 140,560 |

- 正则输入每 31 项中约 1 项来自目标命名空间。模拟构造 ID 文本与执行 `Matcher.find()`，省略了完整注册表、JS、事件、通知与缓存开销。实际规则若更宽，收益可能更小。
- 临时行有 75% 只尝试一个键、25% 追加一次写入。只计行操作，未计 Mixin 和配方生成。大量多键行会增加一层对象和展开开销。
- 原生封存排除了前序写入。拼音树使用前 2,048 个英文名称和 5 个中文样本，包含两个铁锭，比较英文、中文、拼音、首字母与空结果。检查直接调用库和写入器，跳过了生产环境的资源门槛和加载器注入。数据分布与 SDBF 实际提示文本差异较大。
- 两条异步路径将工作及分配转移给后台。样本短，测量时离线验证尚在收尾，墙钟易受调度影响。未测进程 CPU、峰值堆、整帧或整包提速。
- 复现使用 JDK 25、`-Xms96m -Xmx256m -XX:ActiveProcessorCount=2`、26.1.2 编译类、fastutil 8.5.19、JEI 29.43.0.106 及 JECharacters 5.1.0。入口为 `com.tonywww.jeioptimize.platform.index.client.OverlapPassProbe`，传入[前期同一名称文件](p012-results.md) `build/p012-next/names.txt`，SHA-256 为 `9FA80AE9288538B8B154103DA4AF0DF091AAC8797B1742DF197FB0924DBD6BE8`。

## 启用条件与回退

- [原生封存](../src/main/java/com/tonywww/jeioptimize/core/publication/client/NativeSealBatch.java)默认按能力启用。至少 3 个逻辑处理器、256 MiB 堆余量、4,096 项，且至少一个构建器超过 8,192 次写入。验证类资源与结构，核对迟到或不符则沿用原路径。交接后失败走完整重建，取消与旧代次不能发布。其他模组动态改写已加载的方法体可能无法通过资源校验识别。可用 `-Djet.disableNativeSealWorker=true` 排查。
- [拼音索引](../src/main/java/com/tonywww/jeioptimize/platform/index/client/JecSearchBuild.java)只在 `-Djet.experimentalJecIndex=true` 且 Forge 1.20.1、JEI 15.74.0.228、JECharacters 5.1.0、结构与资源匹配时尝试。要求 8,192–120,000 项、至少 3 个逻辑处理器和 512 MiB 堆余量。一个后台写入者保序，积压达到 8,192 次时让出客户端。提前查询、外部写入或故障可触发同步回放，存在长帧和额外内存风险。应观察 `JET JECharacters ordered writer` 的结果与数量。
- [临时 UID 行](../src/main/java/com/tonywww/jeioptimize/core/recipe/TemporaryRecipeUids.java)只在局部变量、调用点、建表工厂与记录结构通过校验时使用。遇到 null、自定义哈希或相等逻辑时沿用 fastutil。可用 `-Djet.disableTemporaryRecipeUids=true` 排查。布尔桶复用另有回调成本，`-Djet.reuseBooleanRecipeBuckets=true` 默认关闭。
- [正则筛选](../src/main/java/com/tonywww/jeioptimize/platform/compat/kubejs/ItemIdPattern.java)只在已核对的 NeoForge 26.1 KubeJS 发布回调生效。考虑到 find 可以从命名空间中间起始，使用后缀判断。标记位、复杂表达式和自定义谓词保留原行为。可用 `-Djet.disableRegexLookup=true` 排查。开启启动分析时对照 `kubejs-item-scan` 和 `kubejs-remove-recipes`，不要与包含它们的回调重复相加。

## 构建与后续核验

三节点 FI R1–R5、接口、配方生命周期、延迟存储、后端、任务队列、发布屏障及启动线程检查通过。接口覆盖 JEI 15.20.0.116、15.74.0.228、19.76.1.484 和 29.43.0.106，以及 JECharacters 5.1.0。另核对 KubeJS Forge 2001.6.5 build 16、26 及 NeoForge 8.0.6 的字节码和拒绝条件。JAR 中的客户端 Mixin 列表都能找到对应类。构建仍有旧接口弃用与跨版本 remap 警告，实际注入与运行时命中需结合日志验证。

冻结基线在 `build/overlap-pass/baseline/`，候选在 `versions/<节点>/build/libs/`，均为 `justenoughthreads-0.15.2+<游戏版本>.jar`。未发布。

| 节点 | 基线 SHA-256 | 候选 SHA-256 |
| --- | --- | --- |
| 1.20.1-forge | `F04F9C82D77AED621991403D0A9406C2A536A71879A023ECCD7751EF52B03EA4` | `1C22539103AEA95C35D0A98B47ABDCAA444C435C74FC1CE265F0F636844FEDB4` |
| 1.21.1-neoforge | `D67B605C0F58BCFD76E77A151C523FD4BF89AF529BBBA397A831D23F25CC4369` | `3825B7332553F5082505ABDA074A6CB7AF6E5089764C935221BF8B3B35372FE3` |
| 26.1.2-neoforge | `341F36F5998B0CE2327558BE6EFDA1A2D1A1C5BEF2B01D6B8ECCBBF79BDD3114` | `C499831F0E4A4B7E22F817AA815DCE44A8F0237E71B94A0F61427357E51004BE` |

实机需等总调度许可。首先核对 ATM9 注册输入与查询差异。SDBF 需分别验证默认与拼音实验路径，记录第一次可用、首搜、配方、拼音、动态增删及最长帧。ATM11 需核实后台封存日志、安装耗时和回调分布。Mystic’s 仅做云端验证。

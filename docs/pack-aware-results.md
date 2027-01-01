# JET 跨整合包启动优化实现记录

[交互流程图](jet-startup-map.html) · [独立矢量图](jet-startup-map.svg) · [流程图复核后的优化与对照](overlap-results.md) · [跨包设计](pack-aware-startup.md) · [SDBF 预算](sdbf-10s-design.md) · [FI 层级](../ARCHITECTURE.md)

**本轮候选已构建。SDBF 约 10 秒和发布期间无明显长帧仍需实机验证。** 旧样本的 43.84 秒只用于拆分成本。新候选没有整合包墙钟、进程 CPU、堆峰值和整帧数据。所有选择均基于加载器、接口、当前输入和可用资源，不按整合包名称分支。

## 如何读图

1. 首次阅读从第 1 页 A0 开始。横向跟踪交接，向下跟踪 JEI 的阶段顺序。观察 A7 → A8 和 A14 附近的等待是否覆盖了别的实际计算。
2. 第 2 页顺着 R0 → R8 拆开配方生成、槽位、UID 和反查。第 3 页从 S1 → S5 → S9 看哪些输入能提前交付，哪些必须等真实数据。S3 和 S8 是可选的排序路径。
3. 第 4 页将 F4 → F5a 的准备与 F6 → F9 的发布连起来看。用最后一帧的色条分清插件、其他发布工作及发布范围外的时间。第 5 页按列比较历史样本，各列刻度独立。图中的黄框和目标时间供讨论。
4. [生成脚本](../scripts/generate-jet-startup-map.py)存放节点说明、关联关系和源文件引用。在仓库根目录运行 `python scripts/generate-jet-startup-map.py` 可重新生成 HTML 与 SVG。

## 本轮代码路径

| 阶段 | 已接入 | 边界与失效 |
| --- | --- | --- |
| 启动与线程交接 | [启动选择](../src/main/java/com/tonywww/jeioptimize/platform/jei/selection/JeiOptMixinPlugin.java)核对调用点。识别到外部异步启动器时让出启动控制。对已确认继承空实现的 ALI 与 ProductiveTrees 方法省掉逐项线程交接，保留原消费者。字体测量要求客户端时，[类别分发](../src/main/java/com/tonywww/jeioptimize/platform/jei/client/ClientPluginStages.java)将至少 8 个插件的一整段交给客户端，沿 JEI 迭代器保序让出 | 验证阶段转发、默认方法与实际类。接口变化、未知消费者、EMI 或 JEMI 回到原路径。保留 ALI 注册配方前的 tick 屏障。JEAsync 的实际组合尚未验证，可用 `-Djet.externalStartupOwner=true` 显式让出 |
| 客户端与发布 | [帧预算](../src/main/java/com/tonywww/jeioptimize/core/runtime/client/ClientFrameBudget.java)按最外层正常游戏帧扣除队列实际耗时。补 tick 不重发整份额度，嵌套渲染不重复领用。普通回调批目标 2 ms，原子段目标 4 ms，绘制预留 2.5 ms | 时间不足可让出两次，随后在安全边界推进，避免饥饿。[发布](../src/main/java/com/tonywww/jeioptimize/core/publication/client/JeiOptRuntimePublication.java)重新核对世代与连接，最后的不可中断段、安装和刷新保留先后顺序。第三方函数一旦进入仍可超时 |
| 配方 | [标准合成取槽](../src/main/java/com/tonywww/jeioptimize/platform/mixin/CraftingInputSlotsMixin.java)在旧版复用同一角色 builder，现代版只按需创建内部网格。角色归并使用单遍只读快照。Forge 砂轮只在首次完整遍历后，跳过已证明稳定且不可附魔的默认物品 | 实际展示、原配方回调、自定义布局、焦点和原料顺序保留。物品构造、能力、迭代器或注入不明时不跳过。砂轮实际命中须看 `JET grindstone candidate reuse`。未重写 GTCEu、Silent Gear 等自定义生成器 |
| 发布候选 | [有序目录](../src/main/java/com/tonywww/jeioptimize/core/snapshot/OrderedCandidateDirectory.java)保留重复出现的每个位置。[平台适配](../src/main/java/com/tonywww/jeioptimize/platform/compat/candidates/ItemCandidates.java)验证 JEI 两种视图读取相同索引、逐项投影后，才允许 Sendims 与 KubeJS 共享原始类型条目。预建按约 0.75 ms 分片，每 32 项检查时间，限定 4,096–250,000 行及至少 256 MiB 堆余量 | 每个消费者重新核对当前条目身份与顺序，支持按原序删除。替换、重排、重载和取消使旧候选失效。保留 OneEnoughItem 别名，动态项交原谓词。原料管理器身份不明时不共享。预建不阻塞发布 |
| 模组回调 | Forge 支持单物品 PartialNBT 及最多 1,024 个选项的普通 Ingredient。NeoForge 26.1 使用实际解析的正则持有者集合。仅对已展开的普通单键列表，前两次不付冷建表成本。NuclearCraft 在一次调用内复用同位素名称 | 仍须通过原 KubeJS 规则和移除通知。Forge 自定义正则保留原扫描。CC:Tweaked 的查询会触发动态配方提供者，保留原遍历。预先删除、跳过脚本和复用动态可见性均未启用 |
| 搜索与复用 | [搜索准备](../src/main/java/com/tonywww/jeioptimize/platform/index/client/OverlappedSearchText.java)提前到额外原料阶段，配方阶段兜底。受限复用纯文本折叠和分词。支持的旧版原生后端可后台预建名称树，最终以 JEI 真实写入绑定 | 小目录、少于 3 个可用处理器、堆余量小于 256 MiB 或低内存模式跳过额外的大规模准备。后台任务迟到不等待。保留第三方搜索、JEC 拼音、动态 Tooltip、标签、脚本与原有的就绪屏障 |
| 跨启动 | `-Djet.persistSearchFragments=true` 显式启用[初始空查询排序复用](../src/main/java/com/tonywww/jeioptimize/platform/index/client/SearchOrderCache.java)，默认关闭。只保存 8,192–262,144 行的整数位置到 `.justenoughthreads/search-order.bin` | 版本、语言、加载器、后端用于先筛选。核对文件长度、校验和、完整排列和本次排序键，每 2,048 行验证顺序和跨页边界，脏页与新增项重排。最终仍按实时可见元素身份和比较器确认。无可用文件、重载、读取迟到或损坏走正常排序。未持久化世界、动态提示、配方或第三方索引 |

## 轻量验证

[检查摘要](audit-pack-aware/checks.txt)记录了三个节点的 FI R1–R5、接口、配方生命周期、搜索后端、队列、发布屏障与启动线程检查。搜索后端每节点有 1,060 次子串对照。最后收紧共享目录的视图校验和短规则策略后，重新构建三个节点，复查三节点 FI 和接口以及 Forge 配方测试。下表为真实 JAR 字节码检查，运行时还要满足表外的对象与环境条件。

| JEI 样本 | 合成输入 | 角色归并 | 新砂轮候选的生成器匹配 |
| --- | --- | --- | --- |
| Forge 15.20.0.116 | Legacy | 原路径 | 否 |
| Forge 15.74.0.228 | Modern | 通过 | 是，仍需构造路径通过 |
| NeoForge 19.76.1.484 | Modern | 通过 | 否 |
| NeoForge 29.43.0.106 | Modern | 通过 | 否 |

还核对了 KubeJS Forge 2001.6.5 build 16、26 与 NeoForge 26.1.2-8.0.6 的事件接口，Sendims 1.2.5、NuclearCraft 1.2.42、Forge 47.4.0 PartialNBT、NeoForge KubeJS 正则集合和 Create 6.0.6。三个成品的客户端 Mixin 清单共 121、121、116 项，均能在相应 JAR 找到类。检查未进行真实游戏混入、世界加载或交互。

### 同输入算法对照

[程序](../scripts/PackAwareProbe.java) · [原始输出](audit-pack-aware/transform.txt)

JDK 17，堆 96–192 MiB，限制为 2 个可用处理器。比较同一进程、相同合成输入的参考算法和候选函数，先核对输出，再预热并轮换测量顺序。表中为 3 组每组 4 次的单次均值中位数。分配只统计调用线程。未加载两套整合包或两版 JAR 对跑。

| 输入 | 参考耗时 → 候选耗时 | 参考分配 → 候选分配 | 需注意 |
| --- | ---: | ---: | --- |
| 10,000 次九槽角色归并 | 3.798 → 1.205 ms | 15,000,070 → 3,800,016 B | 测量归并函数，未计插件布局与 Mixin 守卫 |
| 28,357 个排序键，完全命中 | 1.635 → 0.150 ms | 226,872 → 482,144 B | 排列验证包含在内。未计磁盘、实际元素重绑定与比较器复核 |
| 26,653 行、七条简单谓词，已建表并复核 | 0.282 → 0.234 ms | 384 → 1,144 B | 仍有一次全量身份校验。小差值不宜外推 |
| 相同输入，含建表 | 0.282 → 0.814 ms | 384 → 1,050,888 B | 冷建表慢约 0.53 ms。未模拟惰性栈、NBT 复制、正则或数百条规则 |

这组对照支持减少角色归并的临时对象。排序多用内存，冷建表存在回退风险。最后针对短规则的分支只改调用策略，不改变表中的纯函数。缺少真实命中率前，不能用上述数字估算 SDBF、ATM9 或 ATM11 的整包降幅。

## 复核与诊断

- [JFR 摘要脚本](../scripts/StartupProfileSummary.java)读取 `jet.ClientHandoff` 的入队、首次开始、最后结束和启动线程恢复时间。按阶段分开显示排队、客户端工作、批间空隙和恢复耗时。用 `frameId` 关联回调与外层帧，`queueNs` 为同帧队列累计。回调、队列和帧时间彼此包含，不能相加。已用小型合成 JFR 验证交接时间拆分和按帧关联。
- `-Djet.benchmark=true -Djet.benchmark.profile=true -Djet.benchmark.immediate=true -Djet.benchmark.focus=minecraft:iron_ingot` 用于候选首次操作检查。在非空侧栏可见后首个可用 tick 先查 iron，随后查铁锭配方焦点。焦点查询不等于实际打开 GUI。旧基线没有 immediate 模式，公平比较查询需统一驱动，旧基线的热查询不可用作冷查询对照。
- 单独排查时可使用 `jet.disableCategoryDispatch`、`jet.disableEmptyPluginHandoffs`、`jet.disableSharedFrameBudget`、`jet.disableCraftingInputSlots`、`jet.disableRoleCollection`、`jet.disableGrindstoneCandidates`、`jet.disableItemCandidatePreheat`、`jet.disableSharedItemCandidates`、`jet.disablePartialNbtCandidates`、`jet.disableRegexCandidates`、`jet.disableSendimsCandidates`、`jet.disableIsotopeNames`、`jet.disableEarlySearchPreparation`、`jet.disableSearchLineReuse`、`jet.disableNameIndexWorker`。按需用 JVM 参数 `-D属性名=true` 设置。总开关 `jet.disableNextGeneration` 同时涉及上轮功能，不能当作本轮冻结基线。
- 实机仍需调度许可。ATM9 的 iron 数量和铁锭 OUTPUT 差异沿用[原诊断基线与隔离预算](p012-results.md)，先核对注册输入与逐项摘要。SDBF 需看 JEI 起点至非空侧栏、首查、首次配方操作、拼音与整帧，标记超过 50 ms 的帧。ATM11 另看正则、移除通知和同帧累计。Mystic’s 只在云端，先区分 JEAsync 与 JET 所有权。

## 本地构建身份

保留 0.15.2，未对外发布。冻结基线在 `build/pack-aware/baseline/`，下表的候选已归档至 `build/overlap-pass/baseline/`，用作[下一轮](overlap-results.md)的基线。文件名均为 `justenoughthreads-0.15.2+<游戏版本>.jar`。

| 节点 | 冻结基线 SHA-256 | 本轮候选 SHA-256 |
| --- | --- | --- |
| 1.20.1-forge | `38EB68E5CA33963F567E06E2A02FE1C28E418ABE8C727EFC8DCF95058EB26980` | `F04F9C82D77AED621991403D0A9406C2A536A71879A023ECCD7751EF52B03EA4` |
| 1.21.1-neoforge | `DD2E03FD4B544BA5B89DA8816EEF2EB0C9CAB087841D5C36D0FBF9D41DDAA7D9` | `D67B605C0F58BCFD76E77A151C523FD4BF89AF529BBBA397A831D23F25CC4369` |
| 26.1.2-neoforge | `14EE80ED94E7EE99147BA573C46DE15A057A2278DB4EFBAF2F3627E2E8711EBD` | `341F36F5998B0CE2327558BE6EFDA1A2D1A1C5BEF2B01D6B8ECCBBF79BDD3114` |

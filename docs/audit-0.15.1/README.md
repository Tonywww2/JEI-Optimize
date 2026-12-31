# 派生数据实验附件

[设计与结论](../jei-derived-data-design.md)中的数字来自这里。四个 Java 文件不加入生产或测试源码集，都用 JDK 17 编译，并引用已编译的模组类。

| 文件 | 内容 |
| --- | --- |
| [TextDedupProbe.java](TextDedupProbe.java)、[text-dedup.csv](text-dedup.csv) | 把同一批文本写入 JEI 自己的后缀树，比较逐条写入和去重写入 |
| [CapturedTextProbe.java](CapturedTextProbe.java)、[captured-text.csv](captured-text.csv) | 重放一次真实客户端写入的提示文本和物品名，比较 JEI 的后缀树和 `SharedTextStorage`。文本由只读的 Java agent 在 `GeneralizedSuffixTree.put` 处记录，没有放进仓库。`busy` 和 `quiet` 是小型开发环境的文本在电脑负载高低不同时的两组，`atm9` 是 ATM9 的全部提示文本，预热 3 轮、计时 7 轮，冷启动 3 个新进程。`sf` 是 SF 去掉拼音搜索后的全部提示文本，用 JDK 21 和 JEI 19.27.0.340 重放 |
| [atm9-runs.csv](atm9-runs.csv) | ATM9 的三次启动。第三次改用保存全部文本的记录器，没有 JFR 录制，也没有写入计时 |
| [pack-runs.csv](pack-runs.csv) | 默认打开去重后，ATM11、SDBF 和 SF 的启动。ATM11 副本去掉了 Crash Assistant，SDBF 副本去掉了 SimpleLogin。堆上限都是 8 GB，窗口隐藏 |
| [SortProbe.java](SortProbe.java)、[sort-reuse-cases.txt](sort-reuse-cases.txt) | JEI 15.20 的原生比较器、整数键模板、旧排列加完整验证，以及 15 种必须拒绝的场景、2 种应当复用的场景和 2,000 份随机改动的文件 |
| [ShortListProbe.java](ShortListProbe.java)、[sort-and-lists.csv](sort-and-lists.csv) | 0、1、2 长度模板与普通循环。CSV 同时含排序计时，`list` 开头的是短列表 |

读数时注意以下几点。

- 离线计时期间，同一台电脑上还开着别的游戏。`warm` 取交替运行的中位数和最小值，`cold` 是每个方案 7 个新进程。小于约 10% 的差别不能当结论。
- 文本语料是 ATM9 语言文件里的提示类文字，只用来取得真实的长度分布。每条文本重复几次是按比例构造的。仓库不包含这些文字。
- `text-dedup.csv` 中每组第一行的保留内存包含首次加载的类，不要用来比较。
- `atm9-runs.csv` 的写入时间包含记录器每次写入两次读取时钟的开销。`distinct_texts` 只有去重存储会报告。
- `captured-text.csv` 的 `pinyin` 行把同一批文本写进 Just Enough Characters 的拼音树，用它的真实类、JEI 的移除层和整合包的模糊音设置重放。`sdbf-zh` 是简体中文文本，其余为英文。重放脚本没有放进仓库。
- `captured-text.csv` 的保留内存已重测。原先测量时上一轮的存储还没有释放，原生树少算了 0.17 到 2.8 MiB。
- 排序元素按 433 个模组、6 种类型构造。89,119 个元素时，原生排序预热后约 107 毫秒，与 ATM9 真实录制的 54 到 134 毫秒相符。

## 复测

先编译 1.20.1 节点。`$jei` 是 JEI 15.20.0.120 的 core、common、gui、API 和已映射的 Minecraft JAR，`$lib` 是 Guava、fastutil、Log4j API 及 Mojang 库。`corpus.txt` 每行一条文本。

```powershell
$main = 'versions/1.20.1-forge/build/classes/java/main'
javac -encoding UTF-8 -proc:none -cp "$main;$jei;$lib" -d build/probe docs/audit-0.15.1/SortProbe.java docs/audit-0.15.1/TextDedupProbe.java docs/audit-0.15.1/ShortListProbe.java
java -Xmx500m -XX:+UseSerialGC -cp "build/probe;$main;$jei;$lib" TextDedupProbe corpus.txt legacy warm 2466 0 0.3378 0.4926 0.9
java -Xmx300m -XX:+UseSerialGC -cp "build/probe;$main;$jei;$lib" SortProbe build/probe check
java -Xmx300m -XX:+UseSerialGC -cp "build/probe;$main;$jei;$lib" SortProbe build/probe warm 89119
java -Xmx400m -XX:+UseSerialGC -cp build/probe ShortListProbe 89119
```

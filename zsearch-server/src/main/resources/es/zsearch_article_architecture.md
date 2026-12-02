# zsearch_article 索引架构说明

## 1. 设计目标

面向舆情检索的典型特征：查询短（1~6 字为主）、新词多（IK 词典滞后）、要求高召回、结果按时间而非相关性排序。

索引围绕以下原则设计：

- **不依赖词典**：全文召回统一使用 2-gram，新词、人名、地名、缩写无需入词典即可命中。
- **单字段全文召回**：`title/text/ocr/asr/name` 通过 `copy_to` 汇总到 `all_content`，全文检索只查一个字段，减少 bool 子句数量。
- **单字与多字分流**：单字走 `.single`，二字走 `term` 精确匹配 bigram，三字及以上按模式走 phrase 或 token 召回。
- **精确过滤字段独立**：`address`、`setting_tags`、`source`、`siteId` 使用 keyword，不参与全文打分。
- **契约严格**：`dynamic=strict`，未定义字段直接写入失败，防止上下游字段漂移。

## 2. 索引与部署参数

| 项 | 值 | 说明 |
|---|---|---|
| 索引名 | `zsearch_article` | 单索引、无别名；server 读、Flink 写同名 |
| 分片 / 副本 | 1 / 0 | 单节点部署 |
| refresh_interval | 1s | 搜索近实时 |
| 版本 | ES 7.17.29 | 客户端与服务端一致 |

索引重建期间无法通过别名切换做到无感；需按「停写 → 删除重建 → 回放 → 对账 → 恢复」执行。

## 3. 分析器

| 名称 | 组成 | 用途 |
|---|---|---|
| `ngram_analyzer` | `strip_invisible` → `ngram(2,2)` → `cjk_width` + `lowercase` | 全文召回字段，生成连续 bigram |
| `single_analyzer` | `strip_invisible` → `standard` → `cjk_width` + `lowercase` | 单字检索字段，中文按单字、英文不拆字母 |
| `lowercase_normalizer` | `lowercase` | keyword 字段的大小写归一 |

`strip_invisible` 移除零宽空格、零宽连接符与 BOM，避免采集文本中的不可见字符切断 ngram。

示例：`深圳南山区A股市场` 经 `ngram_analyzer` 切为 `深圳 / 圳南 / 南山 / 山区 / 区a / a股 / 股市 / 市场`。

## 4. 字段模型

### 4.1 全文检索字段

| 字段 | 根字段 | 子字段 | 说明 |
|---|---|---|---|
| `title` | `index:false`，`copy_to: all_content` | `.ngram`、`.single` | 标题不截断；单独检索标题用 `title.ngram` |
| `text` | `index:false`，`copy_to: all_content` | `.ngram`、`.single` | 正文 |
| `ocr` | `index:false`，`copy_to: all_content` | `.ngram`、`.single` | 图片 OCR 文本 |
| `asr` | `index:false`，`copy_to: all_content` | `.ngram`、`.single` | 视频语音转写 |
| `name` | `ngram_analyzer`，`copy_to: all_content` | `.keyword`、`.single` | 账号名；根字段保留 ngram，`name.keyword` 用于精确匹配 |
| `all_content` | `ngram_analyzer` | `.single` | 全文召回唯一入口，不落 `_source` |

关键点：

- `copy_to` 复制的是**原始值**，目标字段会用自己的 analyzer 重新分析，因此 `all_content` 得到的是统一的 bigram。
- `title/text/ocr/asr` 根字段关闭索引，仅保留子字段，省掉一份 IK 倒排；代价是不能再直接查 `title`/`text`，必须查对应子字段。
- `title` 不设 `ignore_above`，标题完整入索引。
- `all_content` 只写不存，`_source` 中不会出现，检索结果直接从原始字段取内容。

### 4.2 精确过滤与业务字段

| 字段 | 类型 | 说明 |
|---|---|---|
| `id` | keyword | 文章主键（32 位十六进制） |
| `source` | keyword + lowercase | 平台标识，term 精确匹配 |
| `siteId` | keyword | 站点 ID（1~8） |
| `userId` | keyword | 账号 ID |
| `address` | keyword + lowercase，`ignore_above:256` | 涉及地，terms 精确过滤，不参与全文 |
| `setting_tags` | keyword，`ignore_above:64` | 命中的监测方案 ID，terms 精确过滤 |
| `emotion` | keyword + lowercase | 情感标签 |
| `content_type` | integer | 1 文本 / 2 图文 / 3 视频 |
| `information_type` | integer | 1 原创 / 2 转发 / 3 评论 |
| `created_at` / `crawler_time` / `indexed_at` | date | 多格式兼容，默认按 `created_at` 排序 |
| `avatar` / `homeUrl` / `imageList` / `videoList` / `url` | keyword，不索引 | 仅存储展示 |
| `repost_count` 等互动数 | long | 展示与筛选 |
| `text_length` | integer | 正文长度 |
| `raw_version` | long | 外部版本号，写入使用 `external_gte` |
| `pipeline_version` | integer | 处理链路版本 |
| `content_hash` | keyword | 内容指纹，用于去重与对账 |

`ignore_above` 限制的是**单个值**的字符长度：超过阈值的元素不进入索引（仍保留在 `_source`），不影响数组元素个数。`address`、`setting_tags` 可以有任意多个元素。

## 5. 查询路由

查询入口为 `SearchExpressionQueryBuilder`，默认搜索引擎为 `FULL_TEXT`，默认匹配模式为 `LOOSE`。

所有查询词先经过 `TextNormalizer.normalize`：NFKC 全半角归一 → 去不可见字符 → 压缩空白 → 繁转简 → 小写。

| 输入 | 查询方式 | 目标字段 |
|---|---|---|
| 单字（如 `深`） | `term` | `all_content.single`（指定 scope 时用对应 `.single`） |
| 二字（如 `深圳`） | `term` | `all_content`（bigram 精确命中） |
| 三字及以上 + PRECISE | `multi_match type=phrase`，`slop=0` | `all_content` |
| 三字及以上 + LOOSE | `multi_match best_fields`，`operator=or` + 动态 `minimum_should_match` | `all_content` |
| 邻近检索 `A*B` | `intervals all_of`，`ordered=false`，`max_gaps=nearSlop` | 含单字用 `.single`，否则用 `all_content` |
| 站点过滤 | `term` | `source` |

LOOSE 模式的最小匹配数：按连续字母数字串长度估算 bigram 数 `n-1`，允许缺失 1 个，即 `max(1, n-2)`。用于容忍 `深圳男生` 与 `深圳的男生` 之间的插入语。

单独检索 title/text/ocr/asr/name 时，`EsSearchScope` 将上述字段替换为对应子字段，路由规则不变。

`term` 查询不经过分词器，因此输入必须已经归一化；二字词必须是连续的字母或数字串，否则不会生成 bigram。

## 6. 写入契约

- `dynamic=strict`：新增字段必须先改 mapping，否则整条文档写入失败。
- 写入侧统一做繁转简（`TextNormalizer.toSimplified`），保证与查询侧一致；历史未转简的数据与新数据在繁体查询下不互通。
- 版本控制：`raw_version` + `external_gte`，重复消息不会回退旧版本。
- `all_content` 由 ES 自动生成，业务侧不需要写。
- `address` 由 HanLP 地名识别（`AddressEnricher`）产出：最多 20 个、单个最长 128 字符；Excel 导入直接使用表格值，不受该上限约束。

## 7. 容量与限制

- 2-gram 会使倒排量约为原文的 2 倍；`all_content` 又与各子字段重复存储索引，磁盘占用明显高于单字段 IK 方案。
- 单字查询走 `.single`，召回面很大，业务层应限制单字查询的使用场景或配合其他过滤条件。
- `setting_tags` 单值超过 64 字符、`address` 单值超过 256 字符时，该值不会被索引，过滤会漏；正常业务值远小于阈值。
- 不支持同义词、IK 语义召回；分词结果完全由字符 bigram 决定。
- 索引重建必须全量回灌 Kafka（默认 7 天窗口），更早数据依赖采集侧存档。

## 8. 重建流程

1. 停写：停止 Flink 作业与 server 侧 `ArticlePipelineWorker` / Excel 导入。
2. 删除并重建：执行 `zsearch_article.http` 第 2、3 步。
3. 回放 Kafka 到 `zsearch_article`（新消费组、空状态、指定时间窗口）。
4. 对账：文档数、抽样字段、`content_hash` 一致性。
5. 恢复实时作业，`external_gte` 保证重叠期间不回退。

## 9. 验证

`zsearch_article.http` 内包含可直接执行的验证步骤：

- mapping 与字段契约检查
- `ngram_analyzer` / `single_analyzer` 分词结果
- 样例文档写入与刷新
- 二字 `term`、多字 phrase、单字 `.single`、`title.ngram`、`name` 检索
- `address` / `setting_tags` 精确过滤
- 样例数据清理

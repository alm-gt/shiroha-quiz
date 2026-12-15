package com.yiqiu.shirohaquiz.api

import org.json.JSONArray
import org.json.JSONObject

/**
 * MCP `tools/list` 的目录（Round 11）。
 *
 * 描述里统一打 `[Read]` / `[Write]` / `[Batch]` / `[Files]` 标签，是为了让模型在只读阶段
 * 不轻易去碰写工具；批量工具的描述里额外写明「先 dryRun 预览再执行」的顺序引导。
 */
internal object McpToolCatalog {

    fun tools(): JSONArray {
        val array = JSONArray()

        // ---------------- 只读 ----------------
        array.put(
            tool(
                "list_questions",
                "[Read] 分页列出某个题库的题目。默认当前题库，可按 all / wrong_book / favorite 过滤；" +
                    "每题只返回 80 字预览，需要全文请再调 get_question。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "filter" to enumProp(listOf("all", "wrong_book", "favorite"), "过滤口径，默认 all"),
                    "page" to int("页码，从 1 开始，默认 1"),
                    "pageSize" to int("每页条数，默认 20，上限 ${McpToolActions.MAX_PAGE_SIZE}")
                )
            )
        )
        array.put(
            tool(
                "get_question",
                "[Read] 读取单道题的完整内容：题干、选项、答案、解析（均为原始 LaTeX 文本，不是渲染后的 HTML）、" +
                    "错题记录与 FSRS 复习状态。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "questionId" to str("题目 id")
                ),
                required = listOf("questionId")
            )
        )
        array.put(
            tool(
                "search_questions",
                "[Read] 在题干与解析里模糊搜索关键词，返回带上下文的片段。默认全库搜索。",
                props(
                    "keyword" to str("关键词，必填"),
                    "bankId" to str("限定题库 id，省略则搜索全部题库"),
                    "limit" to int("最多返回条数，默认 20，上限 ${McpToolActions.MAX_SEARCH_LIMIT}")
                ),
                required = listOf("keyword")
            )
        )
        array.put(
            tool(
                "get_study_stats",
                "[Read] 学习统计：作答量、正确率、错题/收藏数量、平均耗时与按天分布。",
                props(
                    "period" to enumProp(listOf("today", "week", "month", "all"), "统计区间，默认 week")
                )
            )
        )

        // ---------------- 写 ----------------
        array.put(
            tool(
                "update_question",
                "[Write] 修改单道题的 question / options / answer / analysis（只改传入的字段）。" +
                    "改动题干或解析时会同时清掉该题的公式渲染缓存。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "questionId" to str("题目 id"),
                    "patch" to JSONObject()
                        .put("type", "object")
                        .put("description", "只包含需要修改的字段")
                        .put(
                            "properties",
                            JSONObject()
                                .put("question", str("新题干，保留 LaTeX 定界符"))
                                .put(
                                    "options",
                                    JSONObject().put("type", "array").put(
                                        "items",
                                        JSONObject().put("type", "object").put(
                                            "properties",
                                            JSONObject()
                                                .put("key", str("选项号，如 A"))
                                                .put("text", str("选项内容"))
                                        )
                                    )
                                )
                                .put("answer", JSONObject().put("type", "array").put("items", str("答案项")))
                                .put("analysis", str("新解析"))
                        )
                ),
                required = listOf("questionId", "patch")
            )
        )
        array.put(
            tool(
                "add_question",
                "[Write] 往题库末尾追加一道题，结构同导入（question 必填，options/answer/analysis 可选）。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "question" to JSONObject()
                        .put("type", "object")
                        .put("description", "题目对象：question / options / answer / analysis / type")
                ),
                required = listOf("question")
            )
        )
        array.put(
            tool(
                "delete_question",
                "[Write] 删除单道题（破坏性）。必须传 confirm=true 才执行，否则只返回 needConfirm。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "questionId" to str("题目 id"),
                    "confirm" to bool("确认删除，默认 false")
                ),
                required = listOf("questionId")
            )
        )

        // ---------------- 批处理 ----------------
        array.put(
            tool(
                "batch_update_questions",
                "[Batch] 批量修改题目。**必须先传 dryRun=true 预览（默认值），把 preview 给用户确认后，" +
                    "再传 dryRun=false 执行**。单次上限 ${McpToolActions.MAX_BATCH_UPDATE} 条。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "updates" to JSONObject()
                        .put("type", "array")
                        .put("description", "数组，每项 {questionId, patch}")
                        .put(
                            "items",
                            JSONObject().put("type", "object").put(
                                "properties",
                                JSONObject()
                                    .put("questionId", str("题目 id"))
                                    .put("patch", JSONObject().put("type", "object").put(
                                        "description", "同 update_question 的 patch"
                                    ))
                            )
                        ),
                    "dryRun" to bool("默认 true：只预览不写库；确认后再传 false")
                ),
                required = listOf("updates")
            )
        )
        array.put(
            tool(
                "batch_delete_questions",
                "[Batch] 批量删除（破坏性）。必须传 confirm=true 才执行；单次上限 " +
                    "${McpToolActions.MAX_BATCH_DELETE} 道。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "questionIds" to JSONObject()
                        .put("type", "array")
                        .put("items", str("题目 id"))
                        .put("description", "题目 id 数组，最多 ${McpToolActions.MAX_BATCH_DELETE} 个"),
                    "confirm" to bool("确认删除，默认 false")
                ),
                required = listOf("questionIds")
            )
        )

        // ---------------- 工作区文件 ----------------
        array.put(
            tool(
                "list_workspace_files",
                "[Files] 列出工作区 inbox/ 或 plugins/ 下的文件（名称、大小、修改时间）。",
                props("dir" to enumProp(listOf("inbox", "plugins"), "目录，默认 inbox"))
            )
        )
        array.put(
            tool(
                "read_workspace_file",
                "[Files] 读取工作区里的文本文件，超过 64 KB 会截断并标注 truncated。",
                props("path" to str("相对路径，如 inbox/数学.md 或 plugins/combo.js")),
                required = listOf("path")
            )
        )
        array.put(
            tool(
                "write_workspace_file",
                "[Files] 写入工作区文件（仅限 inbox/ 与 plugins/，禁止路径穿越）。" +
                    "必须传 confirm=true 才落盘，否则只返回 needConfirm。inbox 只收 .md/.txt/.json/.csv，" +
                    "plugins 只收 .js/.css。",
                props(
                    "path" to str("相对路径，如 inbox/生词.md"),
                    "content" to str("文件内容（UTF-8 文本）"),
                    "confirm" to bool("确认写入，默认 false")
                ),
                required = listOf("path", "content")
            )
        )

        // ---------------- 日志（Round 12.1） ----------------
        array.put(
            tool(
                "get_app_logs",
                "[Read] 读取本地运行日志（已脱敏，可直接贴给模型排查）。level 为「不低于该级别」：ERROR 只看错误，" +
                    "WARN 含错误，INFO 含三档；省略即全部。结果按时间升序，最多 500 条。",
                props(
                    "level" to enumProp(listOf("ALL", "ERROR", "WARN", "INFO"), "过滤级别，默认 ALL"),
                    "limit" to int("返回行数上限，默认 100，最多 ${McpToolActions.MAX_LOG_LINES}"),
                    "keyword" to str("关键词（大小写不敏感），可选")
                )
            )
        )

        // ---------------- Anki（Round 12） ----------------
        array.put(
            tool(
                "import_anki_deck",
                "[Write] 从工作区读取 .apkg 并解析。默认 dryRun=true 只返回卡组信息与题目数，" +
                    "确认后传 dryRun=false 才创建题库。",
                props(
                    "path" to str("工作区相对路径，如 inbox/数学.apkg"),
                    "dryRun" to bool("默认 true：只预览不建库"),
                    "bankName" to str("可选，覆盖题库名称")
                ),
                required = listOf("path")
            )
        )
        array.put(
            tool(
                "export_anki_deck",
                "[Write] 把整个题库导出为 .apkg。有工作区时写入 inbox/，否则写到 App 私有目录。",
                props(
                    "bankId" to str("题库 id，省略则用当前活跃题库"),
                    "includeMedia" to bool("是否导出图片等媒体，默认 true")
                )
            )
        )

        // ---------------- 原有工具 ----------------
        array.put(
            tool(
                "import_questions",
                "[Write] 把一组题目导入 Shiroha Quiz，新建一个题库。",
                props(
                    "name" to str("题库名称"),
                    "questions" to JSONObject()
                        .put("type", "array")
                        .put("description", "题目数组，至少包含 question 与 answer")
                        .put(
                            "items",
                            JSONObject().put("type", "object").put(
                                "properties",
                                JSONObject()
                                    .put("question", str("题干"))
                                    .put(
                                        "options",
                                        JSONObject().put("type", "array").put(
                                            "items",
                                            JSONObject().put("type", "object").put(
                                                "properties",
                                                JSONObject()
                                                    .put("key", str("选项号"))
                                                    .put("text", str("选项内容"))
                                            )
                                        )
                                    )
                                    .put("answer", JSONObject().put("type", "array").put("items", str("答案")))
                                    .put("analysis", str("解析"))
                                    .put("type", str("single / multiple / judge / blank"))
                            )
                        )
                ),
                required = listOf("name", "questions")
            )
        )
        array.put(
            tool(
                "trigger_sync",
                "[Write] 触发一次 WebDAV 差分同步（异步执行，立即返回）。",
                props()
            )
        )
        array.put(
            tool(
                "install_plugin",
                "[Write] 往工作区 plugins/ 写入一个 .js / .css 插件，上限 256 KB。",
                props("filename" to str("文件名"), "content" to str("文件内容")),
                required = listOf("filename", "content")
            )
        )
        array.put(
            tool(
                "get_status",
                "[Read] 查看活跃题库、题库数量与总题量。",
                props()
            )
        )
        return array
    }

    // ---------------- 构造小工具 ----------------

    private fun tool(
        name: String,
        description: String,
        properties: JSONObject,
        required: List<String> = emptyList()
    ): JSONObject {
        val schema = JSONObject().put("type", "object").put("properties", properties)
        if (required.isNotEmpty()) schema.put("required", JSONArray(required))
        return JSONObject().put("name", name).put("description", description).put("inputSchema", schema)
    }

    /** 保持声明顺序的 properties 构造器（JSONObject 本身无序，这里靠命名稳定即可）。 */
    private fun props(vararg pairs: Pair<String, JSONObject>): JSONObject {
        val json = JSONObject()
        pairs.forEach { (key, value) -> json.put(key, value) }
        return json
    }

    private fun str(description: String): JSONObject =
        JSONObject().put("type", "string").put("description", description)

    private fun int(description: String): JSONObject =
        JSONObject().put("type", "integer").put("description", description)

    private fun bool(description: String): JSONObject =
        JSONObject().put("type", "boolean").put("description", description)

    private fun enumProp(values: List<String>, description: String): JSONObject =
        JSONObject()
            .put("type", "string")
            .put("description", description)
            .put("enum", JSONArray(values))
}
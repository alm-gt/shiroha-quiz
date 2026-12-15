# Shiroha Quiz × MCP 联调指南

给 Claude Desktop、本地 Ollama（配合 MCP 客户端）或任何支持 MCP 的 Agent 用的接入说明。

有两条路，按需要选一条：

| 方式 | 需要电脑装 Node | 地址填什么 | 适合 |
|---|---|---|---|
| **原生 MCP · SSE** | 不需要 | `GET http://手机IP:8080/mcp`（`Accept: text/event-stream`） | 支持 SSE 的客户端 |
| **原生 MCP · Streamable HTTP** | 不需要 | `POST http://手机IP:8080/mcp` | 只支持「POST 一问一答」的客户端（Operit 等） |
| Node 桥接 | 需要 | 本地 stdio 进程 | 只支持 stdio 的老客户端 |

原生 MCP 由 App 内的 NanoHTTPD 直接实现（Round 9），不再需要 `index.js`。

## 0. 前置条件

| 项 | 要求 |
|---|---|
| 手机 | 与电脑在同一 Wi-Fi；App 已安装并能正常打开 |
| App 设置 | 「我的 → 数据管理 → AI 控制接口 (Local API)」打开开关 |
| 工作区 | `install_plugin` 需要先用 SAF 设置工作区 |
| 电脑 | Node.js ≥ 18 |

## 1. 在 App 里取两个值

打开「我的 → 数据管理 → AI 控制接口 (Local API)」：

- **局域网地址**：形如 `http://192.168.1.20:8080`
- **访问令牌**：32 位十六进制串，点一下即可复制

> 令牌等同于这个 App 的 API 密码。若怀疑泄露，点「重置令牌」，旧令牌立即失效（服务会重启）。

## 1.4 服务真的活着吗？先 ping 一下

不用令牌、不用任何客户端，**用手机浏览器**打开：

```
http://127.0.0.1:8080/api/v1/ping
```

看到 `pong` 就说明 HTTP 服务确实在监听；如果浏览器转圈/超时，按顺序排查：

1. 「我的 → 数据管理 → AI 控制接口」开关是否真的在「运行中」（启动失败会自动弹回关闭并提示原因）；
2. 是否开着 **VPN / 系统代理 / Clash 之类**——它们会把回环流量也劫走，关掉再试；
3. 是否打开了「仅本机访问」，此时局域网 IP 连不上是预期行为；
4. `adb logcat -s ShirohaMcp` 看服务端打点（启动绑定地址、每个请求的 method/path、401 原因）。

## 1.5 免密模式（可信网络）

同一分组里有开关「局域网免密访问」，默认关闭。打开后：

- **所有** HTTP / MCP 请求不再校验令牌，客户端里的 Token 可以留空或不填；
- 同一 Wi-Fi 下任何设备都能控制你的题库，**只在自家网络打开**；
- 界面下方常驻警告文案，开着的时候随时能看到风险提示。

关闭开关即恢复令牌校验，无需重启 App（服务会自动重启一次）。

## 1.6 原生 MCP 接入（无需 Node）

App 在同一个 8080 端口上实现了标准 MCP 的 SSE 传输层：

1. 客户端 `GET http://手机IP:8080/mcp`，带 `Authorization: Bearer <token>`（免密模式可不带）。
2. 服务端返回 `text/event-stream`，第一条事件就是端点：

```
event: endpoint
data: /mcp/message?sessionId=3f2c1a9b...
```

3. 客户端把 JSON-RPC 请求 `POST` 到 `/mcp/message?sessionId=...`，服务端**立即回 202**，
   结果通过刚才那条 SSE 流推回来：

```
event: message
data: {"jsonrpc":"2.0","id":1,"result":{...}}
```

支持的 JSON-RPC 方法：`initialize`、`ping`、`tools/list`、`tools/call`。
工具与桥接版完全一致（`import_questions` / `trigger_sync` / `install_plugin` / `get_status`）。

Claude Desktop 若走 HTTP 型 MCP 客户端，直接填 `http://192.168.1.20:8080/mcp` 与令牌即可；
`claude_desktop_config.json` 里也可以写成：

```json
{
  "mcpServers": {
    "shiroha-quiz-direct": {
      "type": "sse",
      "url": "http://192.168.1.20:8080/mcp",
      "headers": { "Authorization": "Bearer 把App里的32位令牌粘在这里" }
    }
  }
}
```

### Streamable HTTP（不需要长连接）

同一个 `/mcp` 也接受 **POST**，一问一答，直接返回 JSON：

```bash
curl -s -X POST http://127.0.0.1:8080/mcp \
  -H "Content-Type: application/json" \
  -H "Authorization: Bearer $SHIROHA_TOKEN" \
  -d '{"jsonrpc":"2.0","id":1,"method":"initialize","params":{}}'
# {"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2024-11-05",...}}
```

- 有 `id` 的请求 → `200` + JSON-RPC 响应体；
- 无 `id` 的通知（notification）→ `202` + 空体（规范如此）；
- `GET /mcp` 但 `Accept` 不含 `text/event-stream`（比如浏览器直接打开）→ 返回一段服务信息 JSON，
  **不会挂住转圈**。

连接保活：SSE 轨道每 15 秒发一条 `: keep-alive` 注释行；30 分钟没有任何读写的会话会被回收。
客户端断开（`DELETE /mcp` 或直接断 TCP）时服务端同步清理会话。

> 注意：Android 的 Doze / 省电策略可能在锁屏后限制后台网络。长时间不用请把 App 切到前台再连。

## 2. 安装桥接（仅老客户端需要）

```bash
cd shiroha-quiz/mcp-bridge
npm install
```

自测一次（不经过 MCP，直接看 HTTP 通不通）：

```bash
export SHIROHA_API_URL=http://192.168.1.20:8080
export SHIROHA_TOKEN=你的令牌

curl -s -H "Authorization: Bearer $SHIROHA_TOKEN" $SHIROHA_API_URL/api/v1/status
# {"app":"shiroha-quiz","version":"0.9.19","bankCount":2,"totalQuestions":120,...}
```

## 3. Claude Desktop 配置

编辑 `claude_desktop_config.json`：

- macOS：`~/Library/Application Support/Claude/claude_desktop_config.json`
- Windows：`%APPDATA%\Claude\claude_desktop_config.json`

```json
{
  "mcpServers": {
    "shiroha-quiz": {
      "command": "node",
      "args": ["/绝对路径/shiroha-quiz/mcp-bridge/index.js"],
      "env": {
        "SHIROHA_API_URL": "http://192.168.1.20:8080",
        "SHIROHA_TOKEN": "把 App 里的 32 位令牌粘在这里"
      }
    }
  }
}
```

改完完全退出 Claude Desktop 再启动（不是关窗口）。启动后对话里应能看到 `shiroha-quiz` 服务器的工具。

## 4. 可用 Tools

工具共 19 个（Round 12 加两个 Anki 卡组工具，Round 12.1 加一个日志工具），描述里带 `[Read]` / `[Write]` / `[Batch]` / `[Files]` 前缀，客户端可直接据此判断风险等级。

### 只读

| Tool | 入参 | 说明 |
|---|---|---|
| `[Read] list_questions` | `bankId?`（缺省=当前题库）、`filter?`=`all`/`wrong_book`/`favorite`、`page?`=1、`pageSize?`=20（≤100） | 分页列题，`questionPreview` 截断 80 字 |
| `[Read] get_question` | `bankId`, `questionId` | 单题全量：题干/选项/答案/解析（**原始 LaTeX 源码，非 HTML**）+ 错题记录 + FSRS 状态 |
| `[Read] search_questions` | `keyword`, `bankId?`（缺省=全部题库）、`limit?`=20（≤100） | 在题干与解析中模糊匹配，`snippet` 取关键词前后各 40 字 |
| `[Read] get_study_stats` | `period?`=`today`/`week`/`month`/`all` | 答题量、正确率、错题/收藏数、平均用时、按日拆解 |
| `[Read] list_workspace_files` | `dir?`=`inbox`/`plugins` | 列文件（名称/大小/修改时间） |
| `[Read] read_workspace_file` | `path`（如 `inbox/数学.md`） | 读文本；超 64 KB 截断并返回 `truncated: true` |
| `[Read] get_status` | 无 | 活跃题库、题库数、总题量 |
| `[Read] get_app_logs` | `level?`=`ALL`/`ERROR`/`WARN`/`INFO`、`limit?`=100（≤500）、`keyword?` | 读取本地运行日志，返回已脱敏的原始行数组；level 为「不低于该级别」 |

### 写入（默认要求确认）

| Tool | 入参 | 保护 |
|---|---|---|
| `[Write] update_question` | `bankId`, `questionId`, `patch{question/options/answer/analysis}` | 只改传入字段；题干或解析变更时同步清掉该文本的排版缓存（`cacheInvalidated: true`） |
| `[Write] add_question` | `bankId`, `question{...}` | 走导入同款单题校验 |
| `[Write] delete_question` | `bankId`, `questionId`, `confirm`=false | 不传 `confirm` 只返回 `needConfirm: true` |
| `[Write] write_workspace_file` | `path`, `content`, `confirm`=false | 仅 `inbox/`（.md/.txt/.json/.csv）与 `plugins/`（.js/.css）；禁 `../`；≤256 KB |
| `[Write] import_questions` | `name`, `questions[]` | 新建题库 |
| `[Write] install_plugin` | `filename`, `content` | 写 `plugins/`，≤256 KB |
| `[Write] trigger_sync` | 无 | 触发 WebDAV 差分同步 |

### 批处理

| Tool | 入参 | 保护 |
|---|---|---|
| `[Batch] batch_update_questions` | `bankId`, `updates[{questionId,patch}]`, `dryRun`=**true** | 默认只预览 `willUpdate` 与前后对照；确认后传 `dryRun=false` 才落库。单次 ≤200 条 |
| `[Batch] batch_delete_questions` | `bankId`, `questionIds[]`, `confirm`=false | 单次 ≤50 条，超限直接报 `too_many_ids` |

### Anki 卡组（Round 12）

| Tool | 入参 | 保护 |
|---|---|---|
| `[Write] import_anki_deck` | `path`（工作区内的 `.apkg`）、`dryRun`=**true** | 默认只解析并返回 `{deckName, questionCount, mediaCount, fields, skippedNotes}`，不落库；传 `dryRun=false` 才建题库。包体 ≤200 MB，仅支持 `collection.anki2/anki21` |
| `[Write] export_anki_deck` | `bankId?`（缺省=当前题库）、`includeMedia`=true | 生成 `.apkg`，有工作区就写入 `inbox/Anki_{题库名}_{时间戳}.apkg` 并返回 `filePath`；无工作区落到应用私有目录。返回 `{success, filePath, sizeBytes, questionCount, mediaCount}` |

Anki 相关约定：字段 1 → 题干，其余字段 → 解析，字段 2 纯文本（≤200 字）→ 答案，题型记为 `SHORT`；媒体按真实文件名解包并重写引用，单包媒体 ≤500 个、总计 ≤200 MB；`collection.anki21b`（zstd）不支持，会明确提示用 Anki 桌面端「导出 → 支持旧版 Anki」。

任何工具发生一次瞬时 IO 异常（如数据库锁冲突）会在 100 ms 后自动重试一次，仍失败才返回错误。

### 四个典型用法

**1. 列出「数学」题库的前 10 道题**

> 帮我列出「数学」题库的前 10 道题。

→ `list_questions {bankId: "数学对应的 id", page: 1, pageSize: 10}`

**2. 搜索包含「极限」的所有错题**

> 搜索包含「极限」的所有错题。

→ `search_questions {keyword: "极限"}` 拿到 `matches`，再对命中的 `questionId` 调 `get_question` 确认，或直接 `list_questions {filter: "wrong_book"}` 交叉核对。

**3. 先预览改解析，再执行**

> 先预览把第 3 题的解析改成「洛必达法则需先验证 0/0 型」，确认无误后再执行。

→ 第一次 `batch_update_questions {dryRun: true}`（或 `update_question` 单条），把 `preview` 里的前后对照贴给用户看；用户点头后再发一次 `dryRun: false`。

**4. 生成这周的学习统计摘要**

> 生成本周的学习统计摘要。

→ `get_study_stats {period: "week"}`，按 `dailyBreakdown` 写成几句话即可。

## 5. 本地 Ollama / 其他 MCP 客户端

只要该客户端支持「stdio 传输的 MCP Server」，配置方式同上：命令 `node`，参数指向 `index.js`，环境变量两个。不需要额外端口。

## 6. HTTP API 速查（不用 MCP 也能直接调）

所有请求必须带：

```
Authorization: Bearer <token>
```

| 方法 | 路径 | 作用 |
|---|---|---|
| GET | `/api/v1/ping` | 返回纯文本 `pong`（**免鉴权**，用于浏览器自检） |
| GET | `/api/v1/status` | 活跃题库 id / 名称、题库数、总题数 |
| GET | `/api/v1/banks` | 全部题库：`id`、`name`、`questionCount`、`folderId`、`groupName` |
| POST | `/api/v1/import` | `{"name":"...","questions":[...]}` 或直接贴整份 JSON 备份 |
| POST | `/api/v1/sync` | 触发 WebDAV 同步（202） |
| POST | `/api/v1/plugins` | `{"filename":"x.js","content":"..."}` |
| GET | `/api/v1/logs?level=ERROR&limit=100&keyword=mineru` | 运行日志（与 MCP `get_app_logs` 同一份实现，已脱敏） |

状态码：`401` 令牌缺失/错误，`400` 参数问题（含未设置工作区），`200/202` 成功，`404` 路径不存在。

日志相关：App 本地日志在 `filesDir/logs/app-YYYY-MM-DD.log`，单文件 2 MB 滚动、保留 7 天、总量 10 MB 上限；崩溃会同步写入当天日志并在下次启动提示。所有对外接口返回的内容都已脱敏（Bearer / token / password / apiKey / JWT → `***`）。

## 7. 常见问题

**连不上 / ECONNREFUSED**
App 是否在前台？开关是否打开？手机与电脑是否在同一网段（很多路由器开了「AP 隔离」会挡住设备互访）。部分 Android 版本对后台进程有限制，锁屏后服务可能被回收，这是系统行为，App 侧不常驻。

**401 但令牌没错**
检查是否漏了 `Bearer ` 前缀，或复制时带了空格/换行。若已打开「局域网免密访问」仍报 401，
说明这个开关没生效（旧版本）或服务在开关变化后没重启——关掉再打开一次开关即可。

**`install_plugin` 返回 no_workspace**
先在「设置工作区」里选一个目录。插件写入的是 `<工作区>/plugins/`，不设置就没有落点。

**导入的题库在哪**
在「题库」页的根目录下，名字就是请求里的 `name`；`questionCount` 为 0 说明题目字段没通过校验（每道题至少要有 `question`）。
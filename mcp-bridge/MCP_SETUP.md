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

| Tool | 入参 | 说明 |
|---|---|---|
| `import_questions` | `name`, `questions[]` | 新建一个题库。`questions` 每项：`question`（必填）、`answer`（必填）、`options[]`、`analysis`、`type` |
| `trigger_sync` | 无 | 触发 WebDAV 差分同步，返回 202 后异步执行 |
| `install_plugin` | `filename`, `content` | 写工作区 `plugins/`；同名覆盖；上限 256 KB；只接受 `.js` / `.css` |
| `get_status` | 无 | 活跃题库、题库数、总题量 |

示例对话：

> 帮我把下面 10 道单选整理成题库「线性代数 第一章」，解析也一起写进去。

Claude 会调用 `import_questions`，App 立刻出现新题库，并自动完成题目编号与选项校验。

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

状态码：`401` 令牌缺失/错误，`400` 参数问题（含未设置工作区），`200/202` 成功，`404` 路径不存在。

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
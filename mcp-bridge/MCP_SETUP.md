# Shiroha Quiz × MCP 联调指南

给 Claude Desktop、本地 Ollama（配合 MCP 客户端）或任何支持 MCP 的 Agent 用的桥接说明。
桥接进程跑在**电脑上**，通过局域网 HTTP 调用手机里的 App，App 不直接暴露到公网。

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

## 2. 安装桥接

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
检查是否漏了 `Bearer ` 前缀，或复制时带了空格/换行。

**`install_plugin` 返回 no_workspace**
先在「设置工作区」里选一个目录。插件写入的是 `<工作区>/plugins/`，不设置就没有落点。

**导入的题库在哪**
在「题库」页的根目录下，名字就是请求里的 `name`；`questionCount` 为 0 说明题目字段没通过校验（每道题至少要有 `question`）。
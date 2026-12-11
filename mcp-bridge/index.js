#!/usr/bin/env node
/**
 * Shiroha Quiz MCP Bridge
 *
 * 把 App 内的 Local API（默认 http://<手机局域网 IP>:8080）包装成 MCP Tools，
 * 让 Claude Desktop / 本地 Ollama 之类支持 MCP 的客户端可以直接：
 *   - import_questions：把题目写进题库
 *   - trigger_sync：触发一次 WebDAV 差分同步
 *   - install_plugin：往工作区 plugins/ 写一个 .js / .css 插件
 *   - get_status（附加）：看当前活跃题库与题量，便于 AI 自己确认上下文
 *
 * 环境变量：
 *   SHIROHA_API_URL  例如 http://192.168.1.20:8080
 *   SHIROHA_TOKEN    App「数据管理 → AI 控制接口」里显示的 32 位令牌
 */

import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";
import axios from "axios";

const API_URL = (process.env.SHIROHA_API_URL || "").replace(/\/+$/, "");
const TOKEN = process.env.SHIROHA_TOKEN || "";

if (!API_URL || !TOKEN) {
  console.error(
    "[shiroha-mcp] 缺少环境变量：请设置 SHIROHA_API_URL 与 SHIROHA_TOKEN（见 MCP_SETUP.md）"
  );
  process.exit(1);
}

const http = axios.create({
  baseURL: API_URL,
  timeout: 60_000,
  headers: {
    Authorization: `Bearer ${TOKEN}`,
    "Content-Type": "application/json",
  },
});

/** 把 axios 的各种失败收敛成一句人能看懂的话，MCP 侧只负责透传。 */
function describeError(error) {
  if (error.response) {
    const data = error.response.data;
    const detail =
      typeof data === "string" ? data : data?.message || data?.error || JSON.stringify(data);
    return `HTTP ${error.response.status}: ${detail}`;
  }
  if (error.code === "ECONNREFUSED") return `连接被拒绝：${API_URL}（App 是否在前台且已开启本地接口？）`;
  if (error.code === "ETIMEDOUT") return "请求超时：确认手机与电脑在同一局域网";
  return error.message || String(error);
}

function jsonResult(payload) {
  return { content: [{ type: "text", text: JSON.stringify(payload, null, 2) }] };
}

function errorResult(message) {
  return { isError: true, content: [{ type: "text", text: message }] };
}

const server = new McpServer({
  name: "shiroha-quiz",
  version: "1.0.0",
});

server.tool(
  "import_questions",
  "把一组题目导入 Shiroha Quiz（新建题库）。questions 每项至少包含 question 与 answer。",
  {
    name: z.string().describe("新题库名称，例如「考研政治 第一章」"),
    questions: z
      .array(
        z.object({
          question: z.string().describe("题干，支持 $...$ / $$...$$ 公式"),
          options: z
            .array(z.object({ key: z.string(), text: z.string() }))
            .optional()
            .describe("选项，判断题/填空题可省略"),
          answer: z.array(z.string()).describe("答案，例如 [\"A\"]"),
          analysis: z.string().optional().describe("解析"),
          type: z
            .string()
            .optional()
            .describe("single / multiple / judge / blank，缺省按选项数量推断"),
        })
      )
      .min(1)
      .describe("题目数组"),
  },
  async ({ name, questions }) => {
    try {
      const { data } = await http.post("/api/v1/import", { name, questions });
      return jsonResult({ ok: true, message: data.message, banks: data.banks });
    } catch (error) {
      return errorResult(describeError(error));
    }
  }
);

server.tool(
  "trigger_sync",
  "触发一次 WebDAV 差分同步（异步，立即返回 202）",
  {},
  async () => {
    try {
      const { data, status } = await http.post("/api/v1/sync", {});
      return jsonResult({ status, ...data });
    } catch (error) {
      return errorResult(describeError(error));
    }
  }
);

server.tool(
  "install_plugin",
  "往 App 工作区的 plugins/ 目录写入一个 .js 或 .css 插件（覆盖同名文件）",
  {
    filename: z.string().describe("文件名，必须以 .js 或 .css 结尾"),
    content: z.string().describe("插件源码，上限 256 KB"),
  },
  async ({ filename, content }) => {
    try {
      const { data } = await http.post("/api/v1/plugins", { filename, content });
      return jsonResult({ ok: true, ...data });
    } catch (error) {
      return errorResult(describeError(error));
    }
  }
);

server.tool(
  "get_status",
  "查看当前活跃题库、题库数量与总题量（确认 App 侧上下文用）",
  {},
  async () => {
    try {
      const { data } = await http.get("/api/v1/status");
      return jsonResult(data);
    } catch (error) {
      return errorResult(describeError(error));
    }
  }
);

const transport = new StdioServerTransport();
await server.connect(transport);
console.error(`[shiroha-mcp] 已连接 ${API_URL}`);
/**
 * ScheduledUtil 远程指令中转 — Cloudflare Workers（免费额度够用）
 *
 * 环境变量（Settings → Variables）:
 *   TRIGGER_TOKEN   必填，与手机 App 里填的 token 一致
 *   DEFAULT_DEVICE  可选，飞书消息未指定设备时使用
 *   DEFAULT_TASK    可选，消息只有「打卡」时用，如 1002
 *
 * 可选绑定 KV 命名空间 COMMANDS（更持久；不绑则用内存，Worker 冷启动会丢）
 */

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

/** @type {Map<string, {task:number, ts:number}>} */
let memoryStore = new Map();

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (request.method === "OPTIONS") {
      return new Response(null, { headers: CORS });
    }

    if (url.pathname === "/" || url.pathname === "/health") {
      return json({
        ok: true,
        service: "ScheduledUtil Remote",
        routes: ["GET /poll", "POST /trigger", "POST /feishu/webhook"],
      });
    }

    if (url.pathname === "/poll" && request.method === "GET") {
      return handlePoll(url, env);
    }

    if (url.pathname === "/trigger" && request.method === "POST") {
      return handleTrigger(request, env);
    }

    if (url.pathname === "/feishu/webhook" && request.method === "POST") {
      return handleFeishuWebhook(request, env);
    }

    return json({ error: "not found" }, 404);
  },
};

async function handlePoll(url, env) {
  const device = url.searchParams.get("device") || "";
  const token = url.searchParams.get("token") || "";
  if (!device || token !== env.TRIGGER_TOKEN) {
    return json({ error: "unauthorized" }, 401);
  }

  const pending = await loadCommand(env, device);
  if (!pending) {
    return json({ task: null });
  }

  await clearCommand(env, device);
  return json({ task: pending.task, ts: pending.ts });
}

async function handleTrigger(request, env) {
  let body = {};
  try {
    body = await request.json();
  } catch (_) {
    return json({ error: "invalid json" }, 400);
  }

  const device = body.device || env.DEFAULT_DEVICE || "";
  const token = body.token || "";
  const task = parseInt(body.task, 10);

  if (!device || token !== env.TRIGGER_TOKEN || !task || task <= 0) {
    return json({ error: "unauthorized or bad task" }, 401);
  }

  await saveCommand(env, device, task);
  return json({ ok: true, device, task });
}

async function handleFeishuWebhook(request, env) {
  const body = await request.json();

  // 飞书 URL 验证
  if (body.type === "url_verification" && body.challenge) {
    return json({ challenge: body.challenge });
  }

  // 加密事件（若配置了 Encrypt Key 需先解密，此处按明文事件处理）
  const eventType = body.header?.event_type || body.event?.type || "";
  if (eventType !== "im.message.receive_v1") {
    return json({ ok: true, ignored: eventType });
  }

  const message = body.event?.message || {};
  const contentRaw = message.content || "{}";
  let text = "";
  try {
    const parsed = JSON.parse(contentRaw);
    text = parsed.text || parsed.content || contentRaw;
  } catch (_) {
    text = contentRaw;
  }

  // 去掉 @机器人 前缀
  text = text.replace(/@_\S+/g, "").trim();

  const task = parseTaskFromText(text, env);
  const device = env.DEFAULT_DEVICE || "";

  if (!task || !device) {
    return json({
      ok: false,
      reason: "no task or DEFAULT_DEVICE not set",
      text,
    });
  }

  await saveCommand(env, device, task);
  return json({ ok: true, device, task, text });
}

function parseTaskFromText(text, env) {
  const m = text.match(/(?:执行|立即|run|打卡|任务)\s*#?\s*(\d{3,6})/i);
  if (m) return parseInt(m[1], 10);

  const num = text.match(/\b(10\d{2,4})\b/);
  if (num) return parseInt(num[1], 10);

  if (/打卡|立即执行|执行任务/i.test(text) && env.DEFAULT_TASK) {
    return parseInt(env.DEFAULT_TASK, 10);
  }
  return 0;
}

async function saveCommand(env, device, task) {
  const entry = { task, ts: Date.now() };
  if (env.COMMANDS) {
    await env.COMMANDS.put(device, JSON.stringify(entry), { expirationTtl: 3600 });
  } else {
    memoryStore.set(device, entry);
  }
}

async function loadCommand(env, device) {
  if (env.COMMANDS) {
    const raw = await env.COMMANDS.get(device);
    return raw ? JSON.parse(raw) : null;
  }
  return memoryStore.get(device) || null;
}

async function clearCommand(env, device) {
  if (env.COMMANDS) {
    await env.COMMANDS.delete(device);
  } else {
    memoryStore.delete(device);
  }
}

function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...CORS, "Content-Type": "application/json" },
  });
}

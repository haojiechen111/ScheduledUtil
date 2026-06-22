/**
 * ScheduledUtil 远程指令中转 — 腾讯云云函数（国内可访问）
 *
 * 密钥二选一（控制台环境变量改不了时，直接改下面 FALLBACK_TOKEN）:
 *   1. 环境变量 TRIGGER_TOKEN（优先）
 *   2. 代码里 FALLBACK_TOKEN（与手机 App 里 token 保持一致）
 *
 * 持久化（解决多实例内存丢失，三选一）:
 *   1. 环境变量 COS_BUCKET + COS_SECRET_ID + COS_SECRET_KEY（推荐，跨实例共享）
 *   2. 函数配置 → 实例配置 → 最大并发数 = 1（仅内存也能用）
 *   3. 不配置时仍用内存，多实例时 trigger 与 poll 可能落到不同实例导致丢指令
 */

const crypto = require("crypto");
const https = require("https");

// ↓↓↓ 环境变量改不了就改这里，然后重新部署 ↓↓↓
const FALLBACK_TOKEN = "MySecret2024xyz";
// ↑↑↑ 改成你自己的密码，与手机 App 里填的 token 相同 ↑↑↑

/** 指令最长保留 2 小时（手机离线过久会过期） */
const MAX_AGE_MS = 2 * 60 * 60 * 1000;

const memoryStore = new Map();
/** 同一设备并发 poll/requeue 时串行化，避免重复取指令 */
const deviceLocks = new Set();

function getToken() {
  return (process.env.TRIGGER_TOKEN || FALLBACK_TOKEN || "").trim();
}

function cosConfig() {
  const bucket = (process.env.COS_BUCKET || "").trim();
  const region = (process.env.COS_REGION || "ap-guangzhou").trim();
  const secretId = (process.env.COS_SECRET_ID || "").trim();
  const secretKey = (process.env.COS_SECRET_KEY || "").trim();
  if (!bucket || !secretId || !secretKey) return null;
  return {
    bucket,
    region,
    secretId,
    secretKey,
    host: `${bucket}.cos.${region}.myqcloud.com`,
  };
}

function storageMode() {
  return cosConfig() ? "cos" : "memory";
}

function commandKey(device) {
  return `scheduledutil/cmd/${device.replace(/[^a-zA-Z0-9_-]/g, "_")}.json`;
}

function camSafeUrlEncode(str) {
  return encodeURIComponent(str)
    .replace(/!/g, "%21")
    .replace(/'/g, "%27")
    .replace(/\(/g, "%28")
    .replace(/\)/g, "%29")
    .replace(/\*/g, "%2A");
}

function cosAuthorization({ method, pathname, headers, secretId, secretKey }) {
  const headerKeys = Object.keys(headers).sort((a, b) =>
    a.toLowerCase().localeCompare(b.toLowerCase())
  );
  const headerList = headerKeys.map((k) => k.toLowerCase()).join(";");
  const headerString = headerKeys
    .map((k) => `${k.toLowerCase()}=${camSafeUrlEncode(headers[k])}`)
    .join("&");

  const now = Math.floor(Date.now() / 1000);
  const signTime = `${now};${now + 1800}`;
  const httpString = `${method.toLowerCase()}\n${pathname}\n\n${headerString}\n`;
  const sha1Http = crypto.createHash("sha1").update(httpString).digest("hex");
  const stringToSign = `sha1\n${signTime}\n${sha1Http}\n`;
  const signKey = crypto.createHmac("sha1", secretKey).update(signTime).digest("hex");
  const signature = crypto.createHmac("sha1", signKey).update(stringToSign).digest("hex");

  return `q-sign-algorithm=sha1&q-ak=${secretId}&q-sign-time=${signTime}&q-key-time=${signTime}&q-header-list=${headerList}&q-url-param-list=&q-signature=${signature}`;
}

function cosRequest(method, objectKey, body) {
  const cfg = cosConfig();
  if (!cfg) return Promise.resolve(null);

  return new Promise((resolve, reject) => {
    const pathname = `/${objectKey}`;
    const headers = { Host: cfg.host };
    if (body) headers["Content-Type"] = "application/json";

    const authorization = cosAuthorization({
      method,
      pathname,
      headers,
      secretId: cfg.secretId,
      secretKey: cfg.secretKey,
    });

    const req = https.request(
      {
        hostname: cfg.host,
        path: pathname,
        method,
        headers: {
          ...headers,
          Authorization: authorization,
          ...(body ? { "Content-Length": Buffer.byteLength(body) } : {}),
        },
      },
      (res) => {
        let data = "";
        res.on("data", (chunk) => {
          data += chunk;
        });
        res.on("end", () => {
          if (res.statusCode >= 200 && res.statusCode < 300) {
            resolve(data);
            return;
          }
          if (method === "GET" && res.statusCode === 404) {
            resolve(null);
            return;
          }
          reject(new Error(`COS ${res.statusCode}: ${data.slice(0, 200)}`));
        });
      }
    );
    req.on("error", reject);
    if (body) req.write(body);
    req.end();
  });
}

async function withDeviceLock(device, fn) {
  while (deviceLocks.has(device)) {
    await new Promise((r) => setTimeout(r, 5));
  }
  deviceLocks.add(device);
  try {
    return await fn();
  } finally {
    deviceLocks.delete(device);
  }
}

async function saveCommand(device, task, ts = Date.now()) {
  const entry = { task, ts };
  memoryStore.set(device, entry);
  const key = commandKey(device);
  try {
    await cosRequest("PUT", key, JSON.stringify(entry));
  } catch (err) {
    console.warn("COS save failed:", err.message);
  }
}

async function loadCommand(device) {
  const key = commandKey(device);
  if (cosConfig()) {
    try {
      const raw = await cosRequest("GET", key);
      if (raw) {
        const entry = JSON.parse(raw);
        memoryStore.set(device, entry);
        return entry;
      }
    } catch (err) {
      console.warn("COS load failed:", err.message);
    }
  }
  return memoryStore.get(device) || null;
}

async function clearCommand(device) {
  memoryStore.delete(device);
  if (!cosConfig()) return;
  const key = commandKey(device);
  try {
    await cosRequest("DELETE", key);
  } catch (err) {
    console.warn("COS delete failed:", err.message);
  }
}

function isExpired(entry) {
  return entry?.ts && Date.now() - entry.ts > MAX_AGE_MS;
}

/** 腾讯云函数 URL + 参数兼容时，query 可能在 queryString 而非 queryStringParameters */
function parseQuery(event) {
  const fromParams = event.queryStringParameters;
  const fromString = event.queryString;

  if (fromParams && typeof fromParams === "object" && Object.keys(fromParams).length > 0) {
    return fromParams;
  }
  if (fromString && typeof fromString === "object" && !Array.isArray(fromString)) {
    return fromString;
  }
  if (typeof fromString === "string" && fromString.length > 0) {
    const out = {};
    for (const part of fromString.split("&")) {
      const [rawKey, rawVal = ""] = part.split("=");
      if (!rawKey) continue;
      out[decodeURIComponent(rawKey)] = decodeURIComponent(rawVal);
    }
    return out;
  }
  return fromParams && typeof fromParams === "object" ? fromParams : {};
}

function parsePath(event) {
  let path =
    event.path ||
    event.requestContext?.path ||
    event.requestContext?.http?.path ||
    "/";
  const q = path.indexOf("?");
  if (q >= 0) path = path.slice(0, q);
  return path;
}

function json(data, status = 200) {
  return {
    statusCode: status,
    headers: {
      "Content-Type": "application/json",
      "Access-Control-Allow-Origin": "*",
      "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
      "Access-Control-Allow-Headers": "Content-Type",
    },
    body: JSON.stringify(data),
  };
}

async function handleRequest(method, path, query, bodyStr) {
  if (method === "OPTIONS") {
    return { statusCode: 204, headers: { "Access-Control-Allow-Origin": "*" }, body: "" };
  }

  if (path === "/" || path === "/health") {
    const mode = storageMode();
    return json({
      ok: true,
      service: "ScheduledUtil Remote (Tencent)",
      storage: mode,
      maxAgeMinutes: MAX_AGE_MS / 60_000,
      warning:
        mode === "memory"
          ? "未配置 COS 且未限制单实例时，trigger 与 poll 可能落到不同实例导致指令丢失。请配置 COS 或将函数最大并发设为 1。"
          : null,
      routes: ["GET /poll", "GET /trigger", "POST /trigger", "GET /requeue", "GET /peek", "GET /selftest"],
    });
  }

  /** 只查看是否有待执行指令，不取出（用于排查 iPhone 是否触发成功） */
  if (path === "/peek" && method === "GET") {
    const device = query.device || "";
    const token = query.token || "";
    if (!device || token !== getToken()) {
      return json({ error: "unauthorized" }, 401);
    }

    const pending = await loadCommand(device);
    if (!pending) return json({ pending: false, storage: storageMode() });
    if (isExpired(pending)) {
      return json({ pending: false, expired: true, storage: storageMode() });
    }
    return json({
      pending: true,
      task: pending.task,
      ts: pending.ts,
      storage: storageMode(),
    });
  }

  /**
   * 同一实例内 trigger + poll，专供 App「测试完整链路」。
   * iPhone 真触发仍依赖 COS 或最大独占配额，否则 trigger/poll 可能跨实例丢指令。
   */
  if (path === "/selftest" && method === "GET") {
    const device = query.device || "";
    const token = query.token || "";
    const task = parseInt(query.task, 10);
    if (!device || token !== getToken() || !task || task <= 0) {
      return json({ error: "unauthorized or bad task" }, 401);
    }

    return withDeviceLock(device, async () => {
      await saveCommand(device, task);
      const pending = await loadCommand(device);
      if (!pending || isExpired(pending)) {
        return json({ ok: false, reason: "command not saved" });
      }
      await clearCommand(device);
      return json({
        ok: true,
        device,
        task: pending.task,
        ts: pending.ts,
        storage: storageMode(),
      });
    });
  }

  if (path === "/poll" && method === "GET") {
    const device = query.device || "";
    const token = query.token || "";
    if (!device || token !== getToken()) {
      return json({ error: "unauthorized" }, 401);
    }

    return withDeviceLock(device, async () => {
      const pending = await loadCommand(device);
      if (!pending) return json({ task: null });
      if (isExpired(pending)) {
        await clearCommand(device);
        return json({ task: null, expired: true });
      }

      await clearCommand(device);
      return json({ task: pending.task, ts: pending.ts });
    });
  }

  /** 手机本地校验失败时把指令放回队列，避免 poll 已清空后无法重试 */
  if (path === "/requeue" && method === "GET") {
    const device = query.device || "";
    const token = query.token || "";
    const task = parseInt(query.task, 10);
    const ts = parseInt(query.ts, 10) || Date.now();
    if (!device || token !== getToken() || !task || task <= 0) {
      return json({ error: "unauthorized or bad task" }, 401);
    }

    return withDeviceLock(device, async () => {
      await saveCommand(device, task, ts);
      return json({ ok: true, device, task, requeued: true });
    });
  }

  if (path === "/trigger" && (method === "POST" || method === "GET")) {
    let device = "";
    let token = "";
    let task = 0;
    if (method === "POST") {
      let body = {};
      try {
        body = JSON.parse(bodyStr || "{}");
      } catch (_) {
        return json({ error: "invalid json" }, 400);
      }
      device = body.device || process.env.DEFAULT_DEVICE || "";
      token = body.token || "";
      task = parseInt(body.task, 10);
    } else {
      device = query.device || process.env.DEFAULT_DEVICE || "";
      token = query.token || "";
      task = parseInt(query.task, 10);
    }
    if (!device || token !== getToken() || !task || task <= 0) {
      return json({ error: "unauthorized or bad task" }, 401);
    }
    return withDeviceLock(device, async () => {
      await saveCommand(device, task);
      return json({ ok: true, device, task, storage: storageMode() });
    });
  }

  return json({ error: "not found" }, 404);
}

/** 腾讯云 Web 函数 / HTTP 触发入口 */
exports.main_handler = async (event) => {
  const method = (event.httpMethod || event.requestContext?.httpMethod || "GET").toUpperCase();
  const path = parsePath(event);
  const query = parseQuery(event);
  const bodyStr = event.body || "";

  return handleRequest(method, path, query, bodyStr);
};

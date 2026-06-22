# 远程执行

## 推荐：腾讯云（国内可用 · 无需飞书审批）

见 **[TENCENT_SETUP.md](./TENCENT_SETUP.md)**

- 个人实名开通，免费额度够用
- 家里 HTTP 触发，公司手机轮询
- **不需要** 飞书企业机器人审批

## 不推荐

| 方案 | 原因 |
|------|------|
| Cloudflare `workers.dev` | 国内 5G / 公司网打不开 |
| 飞书机器人 API | 企业账号需审批发布与读消息权限 |

## 其他文件

- `worker.js` — Cloudflare 版（国内不可用，仅供参考）
- `tencent-scf/index.js` — 腾讯云云函数代码
- `FEISHU_SETUP.md` — 飞书版（企业审批场景不推荐）

const MAX_BYTES = 8192;
const RETENTION_SECONDS = 30 * 24 * 60 * 60;
const REPORT_ID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

function reply(status, headers = {}) {
  return new Response(null, { status, headers: { "Cache-Control": "no-store", ...headers } });
}

async function readReport(request) {
  if (!request.body) return null;
  const reader = request.body.getReader();
  const bytes = new Uint8Array(MAX_BYTES);
  let length = 0;
  try {
    for (;;) {
      const { done, value } = await reader.read();
      if (done) break;
      if (length + value.length > MAX_BYTES) {
        await reader.cancel();
        return undefined;
      }
      bytes.set(value, length);
      length += value.length;
    }
    return JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes.subarray(0, length)));
  } catch {
    return null;
  } finally {
    reader.releaseLock();
  }
}

export default {
  async fetch(request, env) {
    const { pathname } = new URL(request.url);
    if (pathname === "/healthz" && request.method === "GET") return reply(204);
    if (pathname !== "/report") return reply(404);
    if (request.method !== "POST") return reply(405, { Allow: "POST" });
    if (request.headers.get("content-type")?.split(";")[0].trim().toLowerCase() !== "application/json") {
      return reply(415);
    }
    if (Number(request.headers.get("content-length")) > MAX_BYTES) return reply(413);
    try {
      const ip = request.headers.get("CF-Connecting-IP") || "unknown";
      if (!(await env.REPORT_CLIENT.limit({ key: ip })).success ||
          !(await env.REPORT_INTAKE.limit({ key: "report" })).success) {
        return reply(429, { "Retry-After": "60" });
      }
      const report = await readReport(request);
      if (report === undefined) return reply(413);
      if (!report || Object.keys(report).length !== 3 ||
          typeof report.id !== "string" || !REPORT_ID.test(report.id) ||
          request.headers.get("Idempotency-Key") !== report.id ||
          report.category !== "offensive_ai_output" || typeof report.excerpt !== "string" ||
          report.excerpt.length > 1000 || !report.excerpt.trim()) {
        return reply(400);
      }
      const inserted = await env.REPORT_DB.prepare(
        "INSERT INTO reports (id, excerpt, received_at) VALUES (?, ?, unixepoch()) ON CONFLICT(id) DO NOTHING RETURNING id",
      ).bind(report.id, report.excerpt).first();
      if (inserted) return reply(201, { "Report-Receipt": report.id });
      const existing = await env.REPORT_DB.prepare("SELECT excerpt FROM reports WHERE id = ?")
        .bind(report.id).first();
      if (!existing) return reply(503);
      if (existing.excerpt !== report.excerpt) return reply(409);
      return reply(200, { "Report-Receipt": report.id });
    } catch {
      return reply(503);
    }
  },

  async scheduled(_controller, env) {
    await env.REPORT_DB.prepare("DELETE FROM reports WHERE received_at <= unixepoch() - ?")
      .bind(RETENTION_SECONDS).run();
  },
};

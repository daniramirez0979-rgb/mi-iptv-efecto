import { createClient } from "@supabase/supabase-js";
import { importPKCS8, SignJWT } from "jose";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-efecto-push-secret",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { ...cors, "Content-Type": "application/json" } });

async function firebaseAccessToken(sa: Record<string, string>) {
  const key = await importPKCS8(sa.private_key, "RS256");
  const now = Math.floor(Date.now() / 1000);
  const assertion = await new SignJWT({ scope: "https://www.googleapis.com/auth/firebase.messaging" })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" }).setIssuer(sa.client_email)
    .setAudience(sa.token_uri).setIssuedAt(now).setExpirationTime(now + 3600).sign(key);
  const response = await fetch(sa.token_uri, {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({ grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer", assertion }),
  });
  const data = await response.json();
  if (!response.ok || !data.access_token) throw new Error("No se pudo autenticar con Firebase");
  return data.access_token as string;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Método no permitido" }, 405);
  const url = Deno.env.get("SUPABASE_URL"), anon = Deno.env.get("SUPABASE_ANON_KEY"), service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !anon || !service) return json({ error: "Configuración Supabase incompleta" }, 500);
  let body: Record<string, unknown>;
  try { body = await req.json(); } catch { return json({ error: "JSON inválido" }, 400); }
  const db = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });

  if (body.action === "register") {
    const authorization = req.headers.get("Authorization") ?? "";
    if (!authorization.startsWith("Bearer ")) return json({ error: "Sesión requerida" }, 401);
    const client = createClient(url, anon, { auth: { persistSession: false, autoRefreshToken: false }, global: { headers: { Authorization: authorization } } });
    const { data, error } = await client.auth.getUser();
    if (error || !data.user) return json({ error: "Sesión inválida" }, 401);
    const { data: profile, error: profileError } = await db.from("profiles").select("role,active").eq("id", data.user.id).maybeSingle();
    if (profileError || !profile || profile.role !== "admin" || profile.active !== true) return json({ error: "Solo el administrador activo puede registrar el dispositivo" }, 403);
    const token = typeof body.token === "string" ? body.token.trim() : "";
    if (token.length < 30 || token.length > 4096) return json({ error: "Token FCM inválido" }, 400);
    const { error: saveError } = await db.from("admin_push_tokens").upsert({ user_id: data.user.id, token, platform: "android", updated_at: new Date().toISOString() }, { onConflict: "token" });
    if (saveError) return json({ error: "No se pudo guardar el dispositivo" }, 500);
    return json({ ok: true });
  }

  if (body.action === "sale") {
    const supplied = req.headers.get("x-efecto-push-secret");
    const { data: webhookConfig, error: webhookError } = await db
      .from("admin_push_webhook_config")
      .select("webhook_secret")
      .eq("id", true)
      .maybeSingle();
    if (webhookError || !webhookConfig?.webhook_secret || !supplied || supplied !== webhookConfig.webhook_secret) {
      return json({ error: "No autorizado" }, 401);
    }
    const raw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
    if (!raw) return json({ error: "Falta configurar la credencial Firebase Admin SDK" }, 503);
    let sa: Record<string, string>;
    try { sa = JSON.parse(raw); } catch { return json({ error: "Credencial Firebase inválida" }, 500); }
    if (sa.project_id !== "efecto-limpio" || !sa.private_key || !sa.client_email || !sa.token_uri) return json({ error: "Credencial de otro proyecto o incompleta" }, 500);
    const { data: devices, error } = await db.from("admin_push_tokens").select("token");
    if (error) return json({ error: "No se pudieron consultar dispositivos" }, 500);
    if (!devices?.length) return json({ ok: true, sent: 0 });
    const access = await firebaseAccessToken(sa);
    const order = String(body.order_number ?? "nueva"), total = Number(body.total ?? 0);
    let sent = 0; const stale: string[] = [];
    for (const device of devices) {
      const response = await fetch("https://fcm.googleapis.com/v1/projects/efecto-limpio/messages:send", {
        method: "POST", headers: { Authorization: `Bearer ${access}`, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token: device.token,
          notification: { title: "Efecto Limpio · Nueva venta", body: `Pedido #${order} · Total $${total.toLocaleString("es-AR")}` },
          data: { type: "new_vendor_sale", order_number: order, url: "https://daniramirez0979-rgb.github.io/mi-iptv-efecto/efecto-limpio/" },
          android: { priority: "HIGH" }
        }})
      });
      const result = await response.json().catch(() => ({}));
      if (response.ok) sent++;
      else if (result?.error?.details?.some((d: Record<string, unknown>) => d.errorCode === "UNREGISTERED")) stale.push(device.token);
    }
    if (stale.length) await db.from("admin_push_tokens").delete().in("token", stale);
    return json({ ok: true, sent, removed_invalid: stale.length });
  }
  return json({ error: "Acción desconocida" }, 400);
});

import { createClient } from "@supabase/supabase-js";
import { importPKCS8, SignJWT } from "jose";

const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-efecto-push-secret",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json" },
  });

async function firebaseAccessToken(serviceAccount: Record<string, string>) {
  const key = await importPKCS8(serviceAccount.private_key, "RS256");
  const now = Math.floor(Date.now() / 1000);
  const assertion = await new SignJWT({
    scope: "https://www.googleapis.com/auth/firebase.messaging",
  })
    .setProtectedHeader({ alg: "RS256", typ: "JWT" })
    .setIssuer(serviceAccount.client_email)
    .setAudience(serviceAccount.token_uri)
    .setIssuedAt(now)
    .setExpirationTime(now + 3600)
    .sign(key);

  const response = await fetch(serviceAccount.token_uri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  const payload = await response.json();
  if (!response.ok || !payload.access_token) {
    throw new Error("No se pudo obtener el token OAuth de Firebase");
  }
  return payload.access_token as string;
}

Deno.serve(async (req) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Método no permitido" }, 405);

  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
  const serviceRoleKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !anonKey || !serviceRoleKey) {
    return json({ error: "Configuración de Supabase incompleta" }, 500);
  }

  let body: Record<string, unknown>;
  try {
    body = await req.json();
  } catch {
    return json({ error: "JSON inválido" }, 400);
  }

  const adminDb = createClient(supabaseUrl, serviceRoleKey, {
    auth: { persistSession: false, autoRefreshToken: false },
  });

  if (body.action === "register") {
    const authorization = req.headers.get("Authorization") ?? "";
    if (!authorization.startsWith("Bearer ")) return json({ error: "Sesión requerida" }, 401);

    const userClient = createClient(supabaseUrl, anonKey, {
      auth: { persistSession: false, autoRefreshToken: false },
      global: { headers: { Authorization: authorization } },
    });
    const { data: userData, error: userError } = await userClient.auth.getUser();
    if (userError || !userData.user) return json({ error: "Sesión inválida" }, 401);

    const { data: profile, error: profileError } = await adminDb
      .from("profiles")
      .select("role, active")
      .eq("id", userData.user.id)
      .maybeSingle();
    if (profileError || !profile || profile.role !== "admin" || profile.active !== true) {
      return json({ error: "Solo el administrador activo puede registrar este dispositivo" }, 403);
    }

    const token = typeof body.token === "string" ? body.token.trim() : "";
    if (token.length < 30 || token.length > 4096) return json({ error: "Token FCM inválido" }, 400);

    const { error } = await adminDb.from("admin_push_tokens").upsert(
      { user_id: userData.user.id, token, platform: "android", updated_at: new Date().toISOString() },
      { onConflict: "token" },
    );
    if (error) return json({ error: "No se pudo guardar el dispositivo" }, 500);
    return json({ ok: true });
  }

  if (body.action === "sale") {
    const expected = Deno.env.get("EFFECTO_PUSH_WEBHOOK_SECRET");
    const supplied = req.headers.get("x-efecto-push-secret");
    if (!expected || !supplied || supplied !== expected) return json({ error: "No autorizado" }, 401);

    const rawServiceAccount = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
    if (!rawServiceAccount) return json({ error: "Falta configurar Firebase en los secretos de la función" }, 503);

    let serviceAccount: Record<string, string>;
    try {
      serviceAccount = JSON.parse(rawServiceAccount);
    } catch {
      return json({ error: "La credencial de Firebase no tiene formato JSON válido" }, 500);
    }
    if (serviceAccount.project_id !== "efecto-limpio" || !serviceAccount.private_key || !serviceAccount.client_email) {
      return json({ error: "La credencial no corresponde al proyecto Firebase esperado" }, 500);
    }

    const { data: devices, error: devicesError } = await adminDb
      .from("admin_push_tokens")
      .select("token");
    if (devicesError) return json({ error: "No se pudieron consultar los dispositivos" }, 500);
    if (!devices?.length) return json({ ok: true, sent: 0, message: "Todavía no hay dispositivos administradores registrados" });

    const accessToken = await firebaseAccessToken(serviceAccount);
    const orderNumber = String(body.order_number ?? "nueva");
    const total = Number(body.total ?? 0);
    const message = {
      message: {
        token: "",
        notification: {
          title: "Efecto Limpio · Nueva venta",
          body: `Pedido #${orderNumber} · Total $${total.toLocaleString("es-AR")}`,
        },
        data: {
          type: "new_vendor_sale",
          order_number: orderNumber,
          url: "https://daniramirez0979-rgb.github.io/mi-iptv-efecto/efecto-limpio/",
        },
        android: { priority: "HIGH" },
      },
    };

    let sent = 0;
    const stale: string[] = [];
    for (const device of devices) {
      const response = await fetch(
        `https://fcm.googleapis.com/v1/projects/efecto-limpio/messages:send`,
        {
          method: "POST",
          headers: {
            Authorization: `Bearer ${accessToken}`,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({ ...message, message: { ...message.message, token: device.token } }),
        },
      );
      const result = await response.json().catch(() => ({}));
      if (response.ok) {
        sent++;
      } else if (result?.error?.details?.some((d: Record<string, unknown>) => d.errorCode === "UNREGISTERED")) {
        stale.push(device.token);
      }
    }
    if (stale.length) {
      await adminDb.from("admin_push_tokens").delete().in("token", stale);
    }
    return json({ ok: true, sent, removed_invalid: stale.length });
  }

  return json({ error: "Acción desconocida" }, 400);
});

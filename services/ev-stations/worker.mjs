const UPSTREAM = "https://jjkaogvimzwjinqmgdav.supabase.co/functions/v1/get-web-stations";
const APP_ID = "app.morphe.android.apps.maps.automotive";
const UPSTREAM_TIMEOUT_MS = 8000;

function configured(env) {
  return [env.UPSTREAM_API_KEY, env.SUPABASE_PUBLISHABLE_KEY, env.CLIENT_ACCESS_TOKEN]
    .every(value => typeof value === "string" && value.trim().length > 0);
}

function numberParameter(parameters, name) {
  const value = parameters.get(name);
  return value === null || value.trim() === "" ? NaN : Number(value);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const origin = request.headers.get("Origin");
    const headers = new Headers({
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      "Vary": "Origin"
    });
    const reply = (body, status = 200) =>
      new Response(JSON.stringify(body), { status, headers });

    if (origin !== null) {
      if (!env.CLIENT_ORIGIN || origin !== env.CLIENT_ORIGIN) {
        return reply({ error: "Origin not allowed" }, 403);
      }
      headers.set("Access-Control-Allow-Origin", origin);
    }

    if (url.pathname === "/health") {
      if (request.method !== "GET") {
        headers.set("Allow", "GET");
        return reply({ error: "Method not allowed" }, 405);
      }
      return reply({ status: "running", version: "3.2", configured: configured(env), appId: APP_ID });
    }

    if (url.pathname !== "/stations") {
      return reply({ error: "Not found" }, 404);
    }
    if (request.method === "OPTIONS") {
      if (request.headers.get("Access-Control-Request-Method") !== "GET") {
        return reply({ error: "Method not allowed" }, 405);
      }
      headers.set("Access-Control-Allow-Methods", "GET, OPTIONS");
      headers.set("Access-Control-Allow-Headers", "Authorization, Content-Type");
      headers.set("Access-Control-Max-Age", "600");
      return new Response(null, { status: 204, headers });
    }
    if (request.method !== "GET") {
      headers.set("Allow", "GET, OPTIONS");
      return reply({ error: "Method not allowed" }, 405);
    }
    if (!env.CLIENT_ACCESS_TOKEN ||
        request.headers.get("Authorization") !== `Bearer ${env.CLIENT_ACCESS_TOKEN}`) {
      return reply({ error: "Unauthorized" }, 401);
    }
    if (!configured(env)) {
      return reply({ error: "Secrets not configured" }, 503);
    }

    return fetchRegionalStations(url, env, reply);
  }
};

export async function fetchRegionalStations(url, env, reply) {
  const lat = numberParameter(url.searchParams, "lat");
  const lon = numberParameter(url.searchParams, "lon");
  const radius = url.searchParams.has("radius") ? numberParameter(url.searchParams, "radius") : 50;
  const type = url.searchParams.get("type") ?? "ALL";
  if (!Number.isFinite(lat) || lat < -90 || lat > 90 ||
      !Number.isFinite(lon) || lon < -180 || lon > 180 ||
      !Number.isFinite(radius) || radius <= 0 || radius > 50 ||
      !["ALL", "DC", "AC"].includes(type)) {
    return reply({ error: "Invalid search parameters" }, 400);
  }

  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), UPSTREAM_TIMEOUT_MS);
  try {
    const response = await fetch(UPSTREAM, {
      method: "POST",
      headers: {
        "apikey": env.SUPABASE_PUBLISHABLE_KEY,
        "x-api-key": env.UPSTREAM_API_KEY,
        "x-app-id": APP_ID,
        "Content-Type": "application/json"
      },
      body: JSON.stringify({
        p_lat: lat,
        p_lon: lon,
        p_radius_km: radius,
        p_charge_type: type
      }),
      redirect: "manual",
      signal: controller.signal
    });
    if (!response.ok) {
      return reply({ error: "Upstream API request failed", upstreamStatus: response.status }, 502);
    }
    const data = await response.json();
    if (!data || !Array.isArray(data.stations)) {
      return reply({ error: "Invalid station response" }, 502);
    }
    return reply(data);
  } catch {
    return controller.signal.aborted
      ? reply({ error: "Upstream request timed out" }, 504)
      : reply({ error: "Upstream unavailable" }, 502);
  } finally {
    clearTimeout(timeout);
  }
}

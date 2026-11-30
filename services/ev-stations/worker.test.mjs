import assert from "node:assert/strict";
import { afterEach, mock, test } from "node:test";
import worker from "./worker.mjs";

const env = {
  UPSTREAM_API_KEY: "test-upstream-key",
  SUPABASE_PUBLISHABLE_KEY: "test-publishable-key",
  CLIENT_ACCESS_TOKEN: "test-client-token",
  CLIENT_ORIGIN: "http://localhost:8000"
};

function request(query = "lat=13.7563&lon=100.5018", headers = {}) {
  return new Request(`https://worker.example/stations?${query}`, {
    headers: { Authorization: `Bearer ${env.CLIENT_ACCESS_TOKEN}`, ...headers }
  });
}

afterEach(() => mock.restoreAll());

test("forwards the existing search contract and preserves the station response", async () => {
  const stations = { stations: [{ id: "example", name: null, lat: 13.7563, lon: 100.5018 }] };
  const upstream = mock.method(globalThis, "fetch", async (url, options) => {
    assert.equal(url, "https://jjkaogvimzwjinqmgdav.supabase.co/functions/v1/get-web-stations");
    assert.equal(options.method, "POST");
    assert.equal(options.redirect, "manual");
    assert.equal(options.headers["x-api-key"], env.UPSTREAM_API_KEY);
    assert.equal(options.headers["apikey"], env.SUPABASE_PUBLISHABLE_KEY);
    assert.equal(options.headers["x-app-id"], "app.morphe.android.apps.maps.automotive");
    assert.deepEqual(JSON.parse(options.body), {
      p_lat: 13.7563, p_lon: 100.5018, p_radius_km: 50, p_charge_type: "ALL"
    });
    assert.ok(options.signal instanceof AbortSignal);
    return Response.json(stations);
  });
  const response = await worker.fetch(request(), env);
  assert.equal(response.status, 200);
  assert.equal(response.headers.get("Cache-Control"), "no-store");
  assert.deepEqual(await response.json(), stations);
  assert.equal(upstream.mock.callCount(), 1);
});

test("forwards explicit radius and charge type and accepts zero coordinates", async () => {
  mock.method(globalThis, "fetch", async (url, options) => {
    assert.deepEqual(JSON.parse(options.body), {
      p_lat: 0, p_lon: 0, p_radius_km: 10, p_charge_type: "DC"
    });
    return Response.json({ stations: [] });
  });
  const response = await worker.fetch(request("lat=0&lon=0&radius=10&type=DC"), env);
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { stations: [] });
});

test("rejects missing, blank and invalid parameters before calling the provider", async () => {
  const upstream = mock.method(globalThis, "fetch", async () => {
    throw new Error("invalid search reached provider");
  });
  const invalid = [
    "lon=100", "lat=13", "lat=&lon=100", "lat=13&lon=", "lat=%20&lon=100",
    "lat=NaN&lon=100", "lat=91&lon=100", "lat=13&lon=-181", "lat=Infinity&lon=0",
    "lat=13&lon=100&radius=", "lat=13&lon=100&radius=0", "lat=13&lon=100&radius=51",
    "lat=13&lon=100&type=unknown"
  ];
  for (const query of invalid) {
    assert.equal((await worker.fetch(request(query), env)).status, 400, query);
  }
  assert.equal(upstream.mock.callCount(), 0);
});

test("requires the client token and reports incomplete provider configuration", async () => {
  assert.equal((await worker.fetch(new Request("https://worker.example/stations"), env)).status, 401);
  assert.equal((await worker.fetch(request(), { ...env, UPSTREAM_API_KEY: "" })).status, 503);
  assert.equal((await worker.fetch(request(), { ...env, CLIENT_ACCESS_TOKEN: "" })).status, 401);
});

test("allows the configured browser origin and native clients and denies other origins", async () => {
  mock.method(globalThis, "fetch", async () => Response.json({ stations: [] }));
  const response = await worker.fetch(request(undefined, { Origin: env.CLIENT_ORIGIN }), env);
  assert.equal(response.headers.get("Access-Control-Allow-Origin"), env.CLIENT_ORIGIN);
  const denied = await worker.fetch(request(undefined, { Origin: "https://unrelated.example" }), env);
  assert.equal(denied.status, 403);
  assert.equal(denied.headers.get("Access-Control-Allow-Origin"), null);
  const preflight = new Request("https://worker.example/stations", {
    method: "OPTIONS", headers: { Origin: env.CLIENT_ORIGIN, "Access-Control-Request-Method": "GET" }
  });
  assert.equal((await worker.fetch(preflight, env)).status, 204);
});

test("returns bounded errors without forwarding provider credentials or bodies", async () => {
  mock.method(globalThis, "fetch", async () => new Response(env.UPSTREAM_API_KEY, { status: 401 }));
  const response = await worker.fetch(request(), env);
  assert.equal(response.status, 502);
  assert.deepEqual(await response.json(), { error: "Upstream API request failed", upstreamStatus: 401 });
});

test("handles invalid provider JSON, unexpected schema and network failures", async () => {
  for (const body of ["bad json", "null", '{"stations":{}}']) {
    mock.method(globalThis, "fetch", async () => new Response(body));
    assert.equal((await worker.fetch(request(), env)).status, 502);
    mock.restoreAll();
  }
  mock.method(globalThis, "fetch", async () => { throw new Error(env.UPSTREAM_API_KEY); });
  const response = await worker.fetch(request(), env);
  assert.equal(response.status, 502);
  assert.equal((await response.text()).includes(env.UPSTREAM_API_KEY), false);
});

test("aborts a hung provider request and reports timeout", async () => {
  mock.method(globalThis, "setTimeout", callback => {
    queueMicrotask(callback);
    return 1;
  });
  mock.method(globalThis, "clearTimeout", () => {});
  mock.method(globalThis, "fetch", (url, options) => new Promise((resolve, reject) => {
    options.signal.addEventListener("abort", () => reject(new Error("aborted")), { once: true });
  }));
  assert.equal((await worker.fetch(request(), env)).status, 504);
});

test("health and unsupported routes do not contact the provider", async () => {
  const upstream = mock.method(globalThis, "fetch", async () => { throw new Error("unexpected request"); });
  const health = await worker.fetch(new Request("https://worker.example/health"), env);
  assert.equal(health.status, 200);
  assert.equal((await health.json()).configured, true);
  const unconfigured = await worker.fetch(new Request("https://worker.example/health"), {});
  assert.equal((await unconfigured.json()).configured, false);
  assert.equal((await worker.fetch(new Request("https://worker.example/missing"), env)).status, 404);
  assert.equal((await worker.fetch(new Request("https://worker.example/stations", { method: "POST" }), env)).status, 405);
  assert.equal(upstream.mock.callCount(), 0);
});

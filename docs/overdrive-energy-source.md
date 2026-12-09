# OverDrive as the battery source

`BydBatteryPatch` reads the traction battery from the car itself: the BYD SDK on DiLink 3
(`BydEnergyReader`) or the TS car adapter on DiLink 5 (`TsEnergyReader`). On a car where neither
is available or tested — BYD battery is off by default on DiLink 5 — `OverDriveEnergyReader` asks
OverDrive instead. OverDrive runs on the same head unit and already reads the car, so this avoids
a second consumer of the vehicle SDK's single-consumer getters.

The reader is chosen in `BydBatteryPatch.attachBaseContext`: OverDrive when it is configured,
otherwise the BYD SDK, otherwise the TS car adapter — unchanged from before when no OverDrive
config is present.

## Setting it up

1. In OverDrive, find the device token (the same one its web dashboard logs in with).
2. Write `overdrive.json` and push it to the app's own external files directory. adb can write
   there without a storage permission:

   ```bash
   cat > overdrive.json <<'JSON'
   {"baseUrl": "http://127.0.0.1:8080", "token": "<OverDrive device token>"}
   JSON
   adb push overdrive.json /sdcard/Android/data/<patched package>/files/overdrive.json
   ```

3. Turn the BYD battery row on in Maps' settings. It stays off by default on DiLink 5 and on
   untested models, and this change does not alter that default — the switch is still the owner's.
4. Check the log tag `MorpheBydBattery`: `BYD battery on (OverDrive): content://…`, then
   `OverDrive reading valid`. The problem report's `source` field reads `overdrive`.

Delete the file to go back to the previous behaviour.

## What it reads

`GET /api/launcher/v1/summary`, OverDrive's stable aggregation endpoint:

| Sample field | From | Note |
|---|---|---|
| `soc` | `range.socPct` (or `battery.socPct`) | percent |
| `energy` | `battery.usableKwh` × SOC | **estimate**: usable capacity × SOC, not a BMS reading |
| `mileage` | `odometer` from `/api/mqtt/telemetry` | optional; `-1` when unavailable |

The device token is exchanged for a short-lived JWT via `POST /auth/token` and kept in memory
only; the JWT is renewed a minute before it expires and after any 401.

## Two things to know

**Remaining energy is an estimate.** The BYD SDK and the TS adapter report energy from the BMS in
0.1 kWh steps. This reader multiplies usable capacity (nominal × SOH) by SOC, so it moves in SOC
steps instead. Arrival-battery figures will be coarser than on a DiLink 3 car, and wrong by
whatever the SOH estimate is wrong by.

**The odometer is usually missing.** It is not in the launcher summary, so it is read from
OverDrive's MQTT telemetry snapshot, which only answers when the owner has configured the MQTT
publisher. Without it `mileage` is `-1`, which is the existing "unknown" sentinel: `BydCalibration`
skips its odometer-based consumption learning and the rest of the forecast runs as before.

## Transport

A plain socket to the loopback address, not `HttpURLConnection`. Android blocks cleartext HTTP
from targetSdk 28 on and exempts no host, loopback included, so a URL connection would be refused
unless Maps' network security config were rewritten — which would mean touching Google's own. The
socket carries the same request without changing that policy for the rest of the app. The base URL
is rejected unless its host is loopback, so the device token cannot be sent off the car.

Reads only: no vehicle command is sent and no OverDrive setting is changed. Calls run on
`BydBatteryPatch`'s worker thread, which polls every 10 s, with a 1.5 s connect and 2.5 s read
timeout. The config file is read once on the main thread at `attachBaseContext` (a few hundred
bytes).

## Not tested on a car

The endpoints, the JSON field names and the auth flow were read from OverDrive's source. Nothing
here has been compiled against the Android SDK or run on a head unit. Check it with the car parked
and keep the previous APK.

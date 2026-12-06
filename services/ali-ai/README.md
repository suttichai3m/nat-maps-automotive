# ALI / NAT Maps AI Copilot (experimental)

This branch adds an optional Thai/English voice assistant to the available **nat-v4.6-park-log-drive** source. It is **not** a release of V5.3.1 or a signed APK. The actual V5.3.1 source was not in the accessible branches. Do not install over the current newer app until this module is ported to that source, built, signed with the existing signer, and tested. Existing vehicle safety and navigation protections are unchanged.

## Architecture
- Android: ALI footer button and Smart EV menu. Push-to-talk with Android SpeechRecognizer; Android TextToSpeech response if voice installed; text fallback. No always-on microphone.
- Local reads: live SOC when fresh, verified route-session destination forecast when available, current maneuver + up to four following native maneuvers, configured tariff, recorded daily energy estimate. No invented data. No raw telemetry is automatically transmitted to GPT.
- Explicit home/work native navigation after a 30-second spoken/text confirmation; may replace a current route, stated before confirmation. Charger search opens existing native search, subject to existing protections; no automatic waypoint insertion.
- Cloud: optional general conversation, only when the user enables it. Requests are one-shot (not continuous voice streaming or persistent conversational memory). GPT cannot directly call vehicle controls or execute a route. Thai/English voice setting affects the Android recognition/TTS; on-device recognition is not guaranteed and the system speech provider may send audio to its own service.
- OpenAI key exists only as Worker secret; APK uses a separate limited device token encrypted with Android Keystore. Default Cloud off. Worker caps input/output and request rate; the per-location rate limiter is not a global spending cap. Set API budget alerts and monitor usage separately.

## Deploy with the existing OpenAI API key (no need to create a new one if still available)
Use the full secret value for NAT-Grab-AI-Reader only if you have saved it and its permissions allow the Responses API. A masked key or tracking ID cannot authenticate. Do not copy a secret from logs, send it in chat, use it as a device token, or commit it. If the old full value is lost, create a new scoped key without revoking the Grab key.

1. Clone your repository on your Mac, check out branch `nat-ali-ai-copilot`, then open Terminal inside it.
2. Install Node if needed and authenticate Wrangler with your Cloudflare account. Run:
   ```sh
   cd services/ali-ai
   npx wrangler login
   npx wrangler deploy
   npx wrangler secret put OPENAI_API_KEY
   ```
   Paste the existing full OpenAI key only at the secret prompt. If the key already exists as a secret in a different Worker, that secret cannot be read back through normal dashboard; use the original saved value or a new key for this Worker.
3. Create a separate device token locally: `openssl rand -hex 32`. Save it privately. Run `npx wrangler secret put ALI_DEVICE_TOKEN` and paste the new device token. Never use the OpenAI key in this field. Wrangler deploy creates a separate Worker named nat-ali-ai; no existing Worker is modified by this module.
4. Copy the HTTPS workers.dev URL printed by Wrangler. Check the gateway with the two commands below on your own machine; enter device token interactively. Health confirms secret configuration, not API validity. Ask actually invokes the OpenAI model, incurring a small usage charge.
   ```sh
   bash
   read -rsp "ALI device token: " TOKEN; echo
   read -rp "Worker HTTPS URL (no trailing slash): " URL
   curl -sS "$URL/health" -H "Authorization: Bearer $TOKEN"; echo
   curl -sS "$URL/ask" -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" -d '{"text":"สวัสดี ทักทายสั้นๆ"}'; echo
   unset TOKEN URL
   exit
   ```
   Expected health: {"ok":true,"configured":true,"apiVerified":false}. Expected ask: {"ok":true,"reply":"..."}.
   Check openai_auth_or_permission / openai_quota errors at https://platform.openai.com/settings/organization/billing/overview and key permissions.
5. After a compatible Android build is installed: ALI > ตั้งค่า AI > enter the Worker URL and **ALI_DEVICE_TOKEN**, enable AI Cloud, choose voice language and Save. Use Speak or text. Test while safely parked. No API key on head unit.

## Tests and release gate
```sh
node --test services/ali-ai/worker.test.mjs
```
Automated tests use a mocked upstream, never a live OpenAI key. Run NAT integrated MPP workflow on this branch to compile and run existing project tests. No signed APK is produced by the MPP workflow. Port to current V5.3.1 source and confirm app signature/version before actual installation.
Device gate: Thai and English recognition and speech, mic permission denied/revoked, no speech service, network loss, invalid token, incorrect key, quota, no active route, rerouting, missing SOC/forecast, arrival with a charging waypoint, 1–4 future maneuvers, dismiss during request, configuration survives restart, no foreground mic after dismiss, native route confirmation/cancel, no regression to charging, navigation, persistent dashboard, menus, screen layout, and route choice. Treat any missing data as unavailable rather than inventing or using stale values. Verify safe driving ergonomics while parked with real hardware, then passenger-assisted checks; no interaction with settings by driver while driving.

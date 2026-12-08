# NAT diagnostics inbox (Cloudflare Worker + D1)

Pressing **Export Diagnostic TXT + JSON** in NAT also uploads the report here.

1. `cd cloud/nat-diag && npx wrangler d1 create nat-diag` and paste the id into `wrangler.toml`.
2. `npx wrangler d1 execute nat-diag --remote --file=schema.sql`
3. `openssl rand -hex 24` twice; `npx wrangler secret put UPLOAD_KEY` and `npx wrangler secret put READ_KEY`.
4. `npx wrangler deploy`. Optionally route it to a hostname on your domain.
5. GitHub repo secrets `NAT_DIAG_URL` (e.g. `https://nat-diag.<you>.workers.dev`, no trailing slash) and `NAT_DIAG_KEY` (= UPLOAD_KEY), then rebuild the APK.

Read back: `GET /latest?key=READ_KEY`, `/list?key=...`, `/latest?key=...&format=txt`.
The upload key lives only in your own APK. Use only a read-only key for anything you share.

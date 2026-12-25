# LSN+ Community Backend

Deployed Cloudflare Worker: https://lsnplus-community.firewolfjm10.workers.dev
Health route: /api/v1/health

Cloudflare D1 database: lsnplus-community

## API
- GET/POST /api/v1/enemies — shared enemy list.
- GET/POST /api/v1/chat — global LSN+ chat.
- POST /api/v1/admin/ban — add a global LSN+ ban record.
- POST /api/v1/admin/unban — remove a global LSN+ ban record.
- POST /api/v1/admin/whitelist — add/remove/list whitelist entries using action add, remove, or list.
- POST /api/v1/admin/devs — add/remove/list developer records using action add, remove, or list.

Admin routes require actor="_______R________" and the owner admin key in the x-lsn-admin-key header. The client integration must keep that key private and send it only for owner actions. Developer-specific credentials and client-side command integration are a follow-up; a database developer record alone does not grant a secure authenticated session.

## Deploy
Run the D1 schema from this folder and deploy the Worker with Wrangler. Keep the database ID in wrangler.toml aligned with the Cloudflare resource.

## Important limits
These are LSN+ community moderation records. They do not ban or whitelist players on Lifesteal Network itself. That requires an authorized server-side plugin or API. Minecraft usernames supplied by an untrusted client are not proof of identity; do not treat the client username check alone as secure authentication.

## Live service (backend/live)
The mod now uses `lsnplus-live` (https://lsnplus-live.firewolfjm10.workers.dev): one WebSocket per
player carries the shared enemy list, pings, marks and chat, so nothing is polled. It uses the same
D1 database. The older `lsnplus-community` and `cannonlines-party` Workers are left running for
older builds. Test locally with `wrangler dev` and `node test.mjs`; deploy with `wrangler deploy`
from `backend/live`.

# LSN+ Community Backend

This Worker provides one shared chat and enemy list for all LSN+ clients, regardless of which Minecraft server they are playing on.

## Deploy

1. Install Node.js and Wrangler.
2. Create a Cloudflare D1 database.
3. Apply the schema: `wrangler d1 execute lsnplus-community --file=./schema.sql`.
4. Put the database ID in `wrangler.toml`.
5. Deploy with `wrangler deploy`.
6. Copy the Worker URL into the LSN+ client config.

The endpoint is public by design so mod clients can reach it from any server. The Worker validates lengths and data shapes, applies per-client request throttling, and stores chat messages and enemy names in D1. Usernames and UUIDs are Minecraft identifiers supplied by the client; do not use real names or passwords as chat identities.

This service is not deployed by committing the code. It must be deployed to a Cloudflare account before global features can work.

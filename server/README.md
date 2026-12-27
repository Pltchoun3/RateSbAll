# Rate party server

The small server behind `/rpf` (party finder) and the corpse waypoints shared between Rate players in the same mineshaft.
It runs on the free plan of Cloudflare Workers.

[![Deploy to Cloudflare](https://deploy.workers.cloudflare.com/button)](https://deploy.workers.cloudflare.com/?url=https://github.com/Pltchoun3/RateSbAll/tree/main/server)

## Put it online

1. Click the button above, sign in to Cloudflare (a free account is enough) and confirm.
2. Copy the address you get, for example `https://rate-party.yourname.workers.dev`. Opening it shows "Rate party server is running."
3. Write that address in `server/url.txt` on the `main` branch. Every player's Rate reads this file: no new version of the mod is needed.

From a computer with Node.js: `npm install`, then `npx wrangler deploy`.

## What it knows

- Nothing is stored. A party exists while its leader is connected.
- Players prove their account through Mojang, like on any Minecraft server. The account token goes to Mojang only, never here.
- It sees: name, UUID, IP address (to limit connections), the party text, and corpse positions with the Hypixel server name.
- If Mojang does not answer, players are accepted but marked "not verified". Set the variable `STRICT` to `1` to refuse them.

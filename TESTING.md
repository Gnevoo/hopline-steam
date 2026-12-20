# Manual test: host and guest on Steam

Needs the host's PC (A) and at least one guest's PC (B), each with Steam running and signed in to
its own account. More guests work the same way: each Steam route links one guest to the host.
The accounts do not need to be Steam friends. Use the same Minecraft version and loader everywhere.

## Setup

1. On A and B install Hopline built from the `transport-api` branch (`1.1.0-api.1`) and the
   Hopline Steam jar (`hopline-steam-0.2.0-fabric.jar` or `hopline-steam-0.2.0-neoforge.jar`),
   plus Fabric API + Fabric Language Kotlin (Fabric) or Kotlin for Forge (NeoForge).
2. Start Minecraft on A and B. In each `latest.log` expect `Steam transport enabled (app 480)`.
3. Optional check that the switch works: with `-Dhopline.steam=off` the log says `Steam transport
   off` and the invite screen has no Steam line.

## 1. Host status and invite

1. On A, open a singleplayer world, Pause → "Invite friends".
2. Expect a line `Steam: ready` under the LAN/UPnP/P2P lines. Steam on A now shows A as
   "Playing Spacewar". The log says `Steam connected as app 480` and `Steam: hosting on Steam P2P`.
3. The invite is copied to the clipboard; send it to B (any chat).

## 2. Join through Steam only

1. Start B's Minecraft with the JVM argument `-Dhopline.transports=steam` (only the Steam
   transport is tried).
2. Multiplayer → Direct Connection → paste the invite → Join.
3. Expect the join screen to say "Connecting through Steam…", then the world loads. B's log:
   `Steam: connected to the host (direct)` or `(via Steam relay)`; A's log: `Steam: guest
   connected (...)`. About 3 s after the world loads, B's chat shows `Connected through Steam
   (direct) · N ms` (or Valve relay). The logs show `Steam guest connection: ...` / `Steam host
   connection: ...` with the route, ping, rate (2048 KB/s by default) and queue, 5 s after
   connecting and about every minute.
4. Play for a few minutes: walk far to load chunks, place and break blocks, chat. Check `/ping` if
   Hopline shows it. Note the route (direct or relay) and the felt latency.
5. B leaves the world. Within ~2 s both logs show the connection closing; Steam on B stops showing
   Spacewar about 1.5 s later.

## 3. Normal order

1. Restart B without the flag. Join with the same invite.
2. On the same LAN, expect `Join: direct path ok via lan` (Steam not used). On different networks,
   expect Hopline P2P; when P2P only reaches the relay, the log shows `Join: P2P runs through the
   relay; waiting for the add-on routes first`, then `Join: connected through Steam after N ms`.

## 4. Failure cases

1. Quit Steam on A (Steam → Exit), reopen "Invite friends": expect `Steam: Steam not running`;
   the invite has no Steam entry. Start Steam again and re-share the world: `ready` again.
2. Quit Steam on B, join with `-Dhopline.transports=steam`: expect a quick failure screen and
   `Join: Steam offered but not available here` in B's log.
3. Edit one character of the invite's Steam token (decode the base64 JSON, change `addr`, encode):
   A's log must show `a connection did not send the invite's token; closed`, and B cannot join.
4. A closes the world while B is connected: B is disconnected; Steam on A stops showing
   Spacewar.

## What to report

The Minecraft versions and loaders tested, direct or relay route, any errors from both logs
(`Hopline Steam` and `Hopline` loggers), and whether Steam's "Playing Spacewar" status appeared and
cleared as described. Never paste full invites, tokens or peer IPs.

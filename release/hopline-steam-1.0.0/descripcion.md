# Hopline Steam

> **Not affiliated with, endorsed or sponsored by Valve Corporation. Steam is a trademark of Valve Corporation.**

An optional add-on for [Hopline](https://modrinth.com/mod/hopline). When Hopline cannot open a direct path between you and a friend and would fall back to a relay, Hopline Steam lets the connection go through **Steam's P2P networking and Valve's relay network** instead, which is usually faster and smoother.

## How it works

- Hopline tries its usual routes first: same network (LAN), router port mapping (UPnP), then direct peer-to-peer.
- Hopline Steam starts at the same time as peer-to-peer. If a direct path opens, it wins. If peer-to-peer only reaches the host through a relay, Hopline waits a few seconds for Steam and uses it when it connects.
- Every Steam route links **one guest to the host**. The host needs Steam open, and so does every guest who wants to connect through Steam. Players without Steam simply keep using Hopline's other routes.
- **Voice chat goes through Steam too:** Simple Voice Chat and Plasmo Voice, for every guest who has the same voice mod.
- When a session ends up on a slow relay, Hopline tells the player who is missing Steam: a guest without Steam is asked to open it and rejoin, a guest whose host lacks Steam is asked to ask the host, and the host's status screen lists the players on the slow relay. "Don't show again" turns the tip off: `/hopline hint off steam`.

## Requirements

- **Hopline 1.1.0 or newer**, on the host and on every guest who wants Steam.
- **Steam installed, running and signed in**, each player with their own account. The accounts do not need to be Steam friends.
- Fabric: Fabric Language Kotlin. NeoForge: Kotlin for Forge.

## About app ID 480 ("Spacewar") — please read

Hopline Steam does not bundle any Steam library. It talks to the Steam client you already have and identifies itself as **app ID 480, "Spacewar"**, Valve's public test app that many unofficial mods and tools use for Steam networking. In practice this means:

- **It is unofficial.** Hopline Steam is not a Steam game and has no app of its own on Steam.
- **Steam shows you as "playing Spacewar"** while a world is shared or joined through Steam.
- **Steam must be running and signed in.** Without it, Hopline Steam stays quiet and Hopline uses its other routes.
- **Valve could change or restrict app 480 at any time.** If that happens, the Steam route may stop working; Hopline itself keeps working with its own routes. That is why Steam lives in this separate add-on and is not part of Hopline.

## Options

- `-Dhopline.steam=off`: turn the Steam route off without removing the mod.
- `-Dhopline.steam.rate=<KB/s>`: Steam send rate (default 2048 = 2 MiB/s).

## Privacy

The invite's Steam entry holds the host's SteamID64 and a random token, so only people with the invite can connect. Hopline Steam sends nothing anywhere else.

## Support

- Source code: https://github.com/Gnevoo/hopline-steam
- Issues: https://github.com/Gnevoo/hopline-steam/issues
- Discord: https://discord.gg/bYCJXYBxtj
- Ko-fi: https://ko-fi.com/lxgnzlz05

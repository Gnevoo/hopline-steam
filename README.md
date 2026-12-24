**[Español](README.es.md)**

<p align="center"><img src="docs/banner@2x.png" width="720" alt="Hopline Steam"></p>

# Hopline Steam

<p align="center"><a href="https://discord.gg/bYCJXYBxtj">Discord</a> · <a href="https://ko-fi.com/lxgnzlz05">Ko-fi</a> · <a href="https://github.com/Gnevoo/hopline-steam/wiki">Wiki</a> · <a href="https://github.com/Gnevoo/hopline-steam/issues">Issues</a> · <a href="https://github.com/Gnevoo/hopline">Hopline</a></p>

**Hopline Steam is not affiliated with, endorsed or sponsored by Valve Corporation. Steam and the Steam logo are trademarks of Valve Corporation.**

Hopline Steam is an optional add-on for [Hopline](https://github.com/Gnevoo/hopline), the client mod for Fabric, NeoForge and Forge (Minecraft 1.12.2 to 26.4.1) that lets friends join your singleplayer world with an invite code (`hop1:...`) — through LAN, UPnP, Hopline's own P2P hole punching and public relays.

Hopline Steam adds a **"steam" transport**: Steam P2P connections with NAT traversal, plus Valve's Steam Datagram Relay (SDR) network when no direct path is possible. It is opt-in and does not change how Hopline works without it. It plugs into Hopline's public transport API v1 (`dev.hopline.api.transport`).

Hopline Steam **requires Hopline 1.1.0 or newer** (transport API v1) to be installed. Fabric also needs Fabric Language Kotlin; NeoForge and Forge 1.20.1 need Kotlin for Forge (Hopline needs them anyway). Older Forge versions need nothing else. On Forge 1.20.1 it needs Hopline 1.1.1 or newer; on Minecraft 1.12.2 to 1.19.2, Hopline 1.2.0 or newer.

## How it works

- Steam P2P connections handle NAT traversal, so friends can connect without port forwarding.
- When a direct path is not possible, traffic falls back to Valve's Steam Datagram Relay (SDR).
- Hopline tries direct LAN/UPnP first, then its own P2P. Steam starts at the same time as P2P with a 25 s budget; a direct P2P path wins. If P2P only reached the host through a relay, Hopline waits for Steam and uses it when it connects, and stays on the relay if Steam does not.

## Requirements

- **Hopline 1.1.0 or newer** (transport API v1).
- Steam installed, **running and signed in** on the host and on each guest who wants to connect through Steam, each with their own Steam account. A world can have many players: each Steam route links one guest to the host, so the host needs Steam open and every guest who wants Steam needs it open too. Players without Steam keep using Hopline's other routes.
- 64-bit Java (the normal setup for Minecraft).
- Windows, Linux (native Steam; Flatpak may not work) and macOS paths are supported. Tested only on Windows so far.

## App ID 480 ("Spacewar")

Hopline Steam uses Steam's public test app ID **480** ("Spacewar"). While a world is shared or joined through Steam, Steam shows the player as playing **"Spacewar"**. This is expected and harmless.

## No bundled Steam libraries

Hopline Steam does **not** bundle any Steam library. It loads the Steam client library that your installed Steam already provides (`steamclient64.dll` on Windows, `steamclient.so` on Linux, `steamclient.dylib` on macOS). No Steamworks SDK, no `steam_api`.

## How to use

1. Install **Hopline 1.1.0 or newer** and **Hopline Steam** on the host and on each guest who wants to use Steam. Pick the jar for your loader:

   | Loader | Minecraft | Jar |
   |---|---|---|
   | Fabric | 1.16.5, 1.18.2, 1.19.2, 1.20.1 and newer | `hopline-steam-<version>-fabric.jar` |
   | NeoForge | 1.21.1 and newer | `hopline-steam-<version>-neoforge.jar` |
   | Forge | 1.20.1 | `hopline-steam-<version>-forge.jar` |
   | Forge | 1.16.5, 1.18.2 and 1.19.2 | `hopline-steam-<version>-forge-1.16.5-1.19.2.jar` |
   | Forge | 1.12.2 | `hopline-steam-<version>-forge-1.12.2.jar` |

2. The host opens the world to friends with Hopline's **"Invite friends"** button. The invite screen shows a **"Steam: ready"** line (or the reason, such as "Steam not running", if Steam is not available).
3. The invite code then also contains a Steam entry.
4. The friend pastes the code in **Multiplayer → Direct Connection** as usual. Hopline tries direct LAN/UPnP first, then its own P2P. Steam starts at the same time as P2P with a 25 s budget; a direct P2P path wins. If P2P only reached the host through a relay, Hopline waits for Steam and uses it when it connects.

## Slow relay advice

When a session runs over a slow relay, Hopline asks the add-on for advice. A guest without Steam is told to open Steam and rejoin; a guest with Steam whose host lacks it is told to ask the host to open Steam; and a host without Steam sees a section in Hopline's status screen listing the players on the slow relay. To stop showing these hints, run `/hopline hint off steam`.

## Voice chat

Simple Voice Chat and Plasmo Voice also go through Steam when the game does. The host advertises its voice servers in the invite; a guest that has the same voice mod gets its own Steam connection for voice, with unreliable, low-latency delivery, on the same local UDP port the voice mod expects. If that port is taken on the guest's PC, voice skips Steam for that mod and the game connection is unaffected. Hopline's status screen shows the voice bridge.

## Privacy

- The invite's Steam entry contains the host's **SteamID64** and a random per-session token; only someone with the invite can connect.
- By default, Steam decides from the player's own Steam settings whether a direct connection may share IP addresses. Otherwise, traffic goes through Valve's relays, which hide IPs.
- Advanced: the JVM flag `-Dhopline.steam.ice=6` allows direct connections over private and public addresses (`0` = never).

## Flags

- `-Dhopline.steam=off` turns the Steam route off (the add-on stays installed but offers no Steam entry).
- `-Dhopline.steam.rate=<KB/s>` sets the Steam send rate in KB/s (default 2048 = 2 MiB/s).

## Testing flags

- `-Dhopline.transports=steam` on the guest makes Hopline try only the Steam transport (useful for testing this add-on in isolation).

## Terms note

Valve's SDR documentation describes the relay network for games distributed on Steam; this add-on uses the public test app 480 and is opt-in. Use at your own discretion.

## Building

```sh
./gradlew build -Phopline.repo=<path to a Hopline build/repo>
```

Hopline Steam builds against Hopline's transport API v1. Publish Hopline to a local repository first: in a Hopline checkout, `./gradlew :1.16.5-fabric:publishToMavenLocal` (the version in `gradle.properties`). The jars are left in `build/libs/`.

## License

MIT — see [LICENSE](LICENSE). The jars for Forge 1.12.2 to 1.19.2 also contain part of the Kotlin standard library ([notices](THIRD_PARTY_NOTICES.md)).

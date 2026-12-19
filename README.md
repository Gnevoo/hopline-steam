# Hopline Steam

**[Español](README.es.md)**

**Hopline Steam is not affiliated with, endorsed or sponsored by Valve Corporation. Steam and the Steam logo are trademarks of Valve Corporation.**

Hopline Steam is an optional add-on for [Hopline](https://github.com/Gnevoo/hopline), the client mod for Fabric and NeoForge that lets friends join your singleplayer world with an invite code (`hop1:...`) — through LAN, UPnP, Hopline's own P2P hole punching and public relays.

Hopline Steam adds a **"steam" transport**: Steam P2P connections with NAT traversal, plus Valve's Steam Datagram Relay (SDR) network when no direct path is possible. It is opt-in and does not change how Hopline works without it.

Hopline Steam **requires Hopline to be installed**. Fabric also needs Fabric Language Kotlin; NeoForge needs Kotlin for Forge (Hopline needs them anyway).

## How it works

- Steam P2P connections handle NAT traversal, so friends can connect without port forwarding.
- When a direct path is not possible, traffic falls back to Valve's Steam Datagram Relay (SDR).
- Hopline tries transports in order: direct LAN/UPnP first, then its own P2P, then Steam, and only then its public relay.

## Requirements

- Steam installed, **running and signed in on BOTH PCs** (host and guest), with **two different Steam accounts**.
- 64-bit Java (the normal setup for Minecraft).
- Windows, Linux (native Steam; Flatpak may not work) and macOS paths are supported. Tested only on Windows so far.

## App ID 480 ("Spacewar")

Hopline Steam uses Steam's public test app ID **480** ("Spacewar"). While a world is shared or joined through Steam, Steam shows the player as playing **"Spacewar"**. This is expected and harmless.

## No bundled Steam libraries

Hopline Steam does **not** bundle any Steam library. It loads the Steam client library that your installed Steam already provides (`steamclient64.dll` on Windows, `steamclient.so` on Linux, `steamclient.dylib` on macOS). No Steamworks SDK, no `steam_api`.

## How to use

1. Install **Hopline** and **Hopline Steam** on both PCs. The jar is named `hopline-steam-<version>-fabric.jar` or `hopline-steam-<version>-neoforge.jar`; there is one jar for all supported Minecraft versions of that loader (Fabric 1.20.1 and newer, NeoForge 1.21.1 and newer).
2. The host opens the world to friends with Hopline's **"Invite friends"** button. The invite screen shows a **"Steam: ready"** line (or "Steam not running" if Steam is not available).
3. The invite code then also contains a Steam entry.
4. The friend pastes the code in **Multiplayer → Direct Connection** as usual. Hopline tries direct LAN/UPnP first, then its own P2P, then Steam, and only then its public relay.

## Privacy

- The invite's Steam entry contains the host's **SteamID64** and a random per-session token; only someone with the invite can connect.
- By default, Steam decides from the player's own Steam settings whether a direct connection may share IP addresses. Otherwise, traffic goes through Valve's relays, which hide IPs.
- Advanced: the JVM flag `-Dhopline.steam.ice=6` allows direct connections over private and public addresses (`0` = never).

## Testing flags

- `-Dhopline.transports=steam` on the guest makes Hopline try only the Steam transport (useful for testing this add-on in isolation).

## Terms note

Valve's SDR documentation describes the relay network for games distributed on Steam; this add-on uses the public test app 480 and is opt-in. Use at your own discretion.

## Building

```sh
./gradlew build -Phopline.repo=<path to a Hopline build/repo>
```

Hopline itself is published with `./gradlew publish`. The outputs are `build/libs/hopline-steam-<version>-fabric.jar` and `build/libs/hopline-steam-<version>-neoforge.jar`.

## License

MIT — see [LICENSE](LICENSE).

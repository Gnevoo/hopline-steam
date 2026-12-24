# Decisions

## 2026-12-19: our own minimal Steam layer, no SDK

**Decision.** Hopline Steam talks to the Steam client library the player already has installed
(`steamclient64.dll` on Windows, `steamclient.so` on Linux, `steamclient.dylib` on macOS) through
JNA. It uses no Steamworks SDK, no steamworks4j, and ships no `steam_api64.dll` or other native
file.

**Why.** The user's choice: no redistribution of Valve binaries and no third-party wrapper. The
client library exports `CreateInterface` and the `Steam_*` pipe functions that `steam_api` itself
uses, and it keeps serving old interface versions, so a pinned version keeps a fixed vtable.

**How it works (verified on Windows 11, Steam client of 2026-12, JNA 5.12.1, Java 21):**
- Library path: `HKCU\Software\Valve\Steam\ActiveProcess\SteamClientDll64` while Steam runs, else
  `SteamPath` + `steamclient64.dll`. `SetDllDirectoryW(<Steam folder>)` around the load so the
  library finds `tier0_s64.dll` and `vstdlib_s64.dll`; reset afterwards.
- App id: `SetEnvironmentVariableW("SteamAppId"/"SteamGameId", "480")` (libc `setenv` elsewhere)
  before `ConnectToGlobalUser`, as `SteamAPI_Init` does. Java's `System.getenv` is a copy, so the
  native environment must be written, and it must be written **before the library is loaded**:
  its C runtime copies the environment at load time, and setting the variables afterwards gives
  "Don't know our AppID. Order of init bug?" and no listen socket. In that order it works: Steam
  reported the session as Spacewar, and the relay config was fetched for `appid=480`.
- `CreateInterface("SteamClient023")` → `CreateSteamPipe` (0) → `ConnectToGlobalUser` (2) →
  `GetISteamGenericInterface` (12) for `SteamNetworkingSockets012` and `SteamNetworkingUtils004`,
  `GetISteamUser` (5) `SteamUser023`, `GetISteamFriends` (8) `SteamFriends017`. A bogus version
  (`SteamNetworkingSockets999`) returns null, so version mismatches fail cleanly.
- `GetIdentity` (sockets 21) returned type 16 (SteamID) with the signed-in account's id, which
  checks the sockets vtable up to index 21 against the registry's `ActiveUser`.
- `InitRelayNetworkAccess` is the SDK's inline `CheckPingDataUpToDate(1e10f)` (utils 7).
  `GetRelayNetworkStatus` (utils 1) went 2 → 3 → 100 in about 5 s: "OK. Relays: 26 valid".
- Loopback P2P to our own identity on one PC: `CreateListenSocketP2P` (2), `ConnectP2P` (3), the
  status callback 1221 read with `Steam_BGetCallback`/`Steam_FreeLastCallback`,
  `AcceptConnection` (4), state 3 on both ends, `SendMessageToConnection` (11),
  `ReceiveMessagesOnConnection` (14), the message's own `m_pfnRelease`, `CloseConnection` (5),
  `CloseListenSocket` (6), `ReleaseUser` (4) and `BReleaseSteamPipe` (1) all worked.
- Every index, offset and constant lives in `SteamAbi.kt` with the header line it comes from.
- Methods are called through the vtable with the interface pointer as the first argument (x64
  only). C++ `bool` returns are masked to the low byte. Struct-returning methods (e.g.
  `ISteamUser::GetSteamID`, which MSVC returns through a hidden pointer) are avoided.
- Polling over callbacks: connection states come from `GetConnectionInfo`; only accepting incoming
  connections needs a callback, read on our own pipe by one pump thread.

**Not verified yet:** Linux and macOS (paths and `setenv` are written but untested), and the host
and guest on separate PCs and accounts (see `TESTING.md`).

## 2026-12-19: the connection to Steam is held only while needed

Steam shows the player "in Spacewar" from `ConnectToGlobalUser` until the pipe is released. The
add-on opens the pipe when a world starts being shared or a guest connects through Steam, and
releases it 1.5 s after the last user (so lingering closes flush and bridge threads finish their
last call). Loading the library itself does not show anything in Steam.

## 2026-12-19: invite entry and access control

The entry is `{type:"steam", addr:"<steamid64>/<token>"}`, the token being 16 random bytes per
shared session. A guest's first message on the connection is `HLS1` + token; the host opens the TCP
connection to the world only when it matches (constant-time comparison). Knowing someone's SteamID
is therefore not enough to reach their world, matching Hopline's own invites. Virtual port 0x484C,
so other app-480 mods on the same account do not collide with ours.

## 2026-12-19: data path

Each Minecraft TCP connection is one Steam connection: every socket read (up to 64 KiB) becomes one
reliable, no-Nagle message, and messages are written back in order. Steam's global send buffer is
raised to 1 MiB (Steam's default is 512 KiB; `-Dhopline.steam.sendBufferKb` overrides it for
benchmarks) so chunk bursts do not hit `k_EResultLimitExceeded` often; when they do, the sender waits 2 ms
and retries. The receive side polls every 0.5 ms when idle.

## 2026-12-19: IP sharing follows the player's Steam setting

`P2P_Transport_ICE_Enable` is left at Steam's default (-1: the player's own Steam setting decides
whether direct connections may share IP addresses; otherwise traffic goes through Valve's relays).
`-Dhopline.steam.ice=<n>` overrides it for testing.

## 2026-12-19: Valve's terms

Valve's SDR documentation describes the relay network as a service for games distributed on Steam,
and app 480 is Valve's public test app, not ours. The user knows this and chose to ship the Steam
transport as an opt-in add-on, separate from Hopline, with the README stating that it is not
affiliated with Valve and that Steam will show "Spacewar".

## 2026-12-19: one jar per loader, no Minecraft classes

The add-on uses only Hopline's public transport API (`dev.hopline.api.transport`: `HoplineTransports`,
API version 1, checked at runtime), JNA, SLF4J and the loader's entrypoint, so it is built once per
loader with a wide Minecraft range instead of Hopline's twelve Stonecutter combos. JNA 5.12.1
(Minecraft 1.20.1's version) is the compile target; later Minecraft versions ship newer JNA.

## Transport API v1 (2026-12-20)

Hopline Steam now registers itself through Hopline's public transport API and uses only
`dev.hopline.api.*` (`HoplineTransports.register`, `HoplineTransport`, `RouteTunnel`, `HostedRoute`,
`TransportStatus`, `RouteAdvice`); the old internal provider registry no longer exists. Hopline
itself ships no Steam code: by the user's decision Steam stays an add-on, so Hopline can ship
without the app-480 risk. The add-on therefore needs Hopline 1.1.0 or newer (transport API 1), and it
checks the API version at runtime. The slow-relay advice texts (what an affected guest or host is
shown) live in this add-on, not in Hopline.

## Voice over Steam (2026-12-21)

Uses Hopline 1.1.0's `HoplineVoice`. The host appends its voice servers to the Steam address
(`;svc=<port>;plasmo=<port>`). A guest with that voice mod opens one more Steam connection per mod
to the same virtual port, sends a voice hello (`HLV1`, token, mod id) and waits for the host's ack
(`HLVA`) before sending datagrams, so an unreliable datagram can never arrive before the reliable
hello. After the ack both sides send unreliably with no delay (dropped rather than queued). The guest
binds 127.0.0.1 on the host's port number, because voice clients dial the address they joined; if
that port is taken it skips voice for that mod. Not covered by the live test: on one machine the
guest's port would collide with the host's voice server.

## Minecraft 1.12.2 to 1.19.2 (2026-12-24)

The add-on still has no Minecraft code, so the same classes serve the old versions that Hopline 1.2.0 supports:

- **Java 8 bytecode everywhere** (1.12.2 and 1.16.5 run on it). `ProcessHandle` was replaced by `OpenProcess` on Windows
  and `/proc` on Linux.
- **JNA 4.4.0** is what 1.12.2 and 1.16.5 ship: `Native.loadLibrary` instead of `Native.load`. `testOld` runs every test
  on Java 8 with that JNA.
- **Log4j instead of SLF4J**, which 1.12.2 and 1.16.5 do not have.
- **Two more Forge jars.** Forge before 1.20.1 has no recent Kotlin; Hopline carries a relocated copy there and this
  add-on carries its own under `dev.hopline.steam.shadow` (two mods cannot share a package on Forge 1.18+). The only
  Kotlin type in the calls between them is the `() -> Boolean` of `HoplineTransport.connect`, so that method lives in one
  Java class, `CancellableTransport`, relocated to Hopline's names; the build fails if another call crosses.
  Forge 1.12.2 is apart because of its entry point, metadata and `.lang` files.
- It compiles against `hopline-fabric-1.16.5`, the Java 8 build. The API has not changed since 1.1.0, so newer Minecraft
  versions keep their old minimum Hopline version.

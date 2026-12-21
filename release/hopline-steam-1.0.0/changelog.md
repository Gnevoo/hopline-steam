# Hopline Steam 1.0.0

First public release.

- Steam route for Hopline 1.1.0+ through Hopline's transport API: Steam P2P with NAT traversal and Valve's relay network, using the Steam client you already have (app ID 480, Spacewar).
- Starts alongside Hopline's peer-to-peer attempt; a direct path wins, a relayed one waits for Steam.
- Fixed 2 MiB/s send rate with an adaptive guard that backs off on loss or a growing queue.
- Voice chat over Steam: Simple Voice Chat and Plasmo Voice, one unreliable low-latency Steam connection per voice mod.
- Chat line after joining: direct or through Valve's relay, with the ping.
- Slow-relay tips for guests and hosts without Steam, with "Don't show again".
- One jar per loader for every Minecraft version Hopline supports.

Source: https://github.com/Gnevoo/hopline-steam

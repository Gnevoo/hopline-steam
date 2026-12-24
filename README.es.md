**[English](README.md)**

<p align="center"><img src="docs/banner@2x.png" width="720" alt="Hopline Steam"></p>

# Hopline Steam

<p align="center"><a href="https://discord.gg/bYCJXYBxtj">Discord</a> · <a href="https://ko-fi.com/lxgnzlz05">Ko-fi</a> · <a href="https://github.com/Gnevoo/hopline-steam/wiki">Wiki</a> · <a href="https://github.com/Gnevoo/hopline-steam/issues">Incidencias</a> · <a href="https://github.com/Gnevoo/hopline">Hopline</a></p>

**Hopline Steam no está afiliado con Valve Corporation ni cuenta con su aprobación o patrocinio. Steam y el logotipo de Steam son marcas comerciales de Valve Corporation.**

Hopline Steam es un complemento opcional para [Hopline](https://github.com/Gnevoo/hopline), el mod cliente para Fabric, NeoForge y Forge (de Minecraft 1.12.2 a 26.4.1) que permite que tus amigos se unan a tu mundo de un jugador con un código de invitación (`hop1:...`) — por LAN, UPnP, el propio P2P de Hopline con hole punching y repetidores públicos.

Hopline Steam añade un transporte **"steam"**: conexiones P2P de Steam con cruce de NAT, además de la red Steam Datagram Relay (SDR) de Valve cuando no es posible un camino directo. Es opcional (opt-in) y no cambia el funcionamiento de Hopline sin él. Se conecta a la API de transporte pública v1 de Hopline (`dev.hopline.api.transport`).

Hopline Steam **requiere Hopline 1.1.0 o posterior** (API de transporte v1). En Fabric también se necesita Fabric Language Kotlin; en NeoForge y Forge 1.20.1, Kotlin for Forge (Hopline los necesita de todos modos). Las versiones anteriores de Forge no necesitan nada más. En Forge 1.20.1 hace falta Hopline 1.1.1 o posterior; de Minecraft 1.12.2 a 1.19.2, Hopline 1.2.0 o posterior.

## Cómo funciona

- Las conexiones P2P de Steam se encargan de cruzar el NAT, así que tus amigos pueden conectarse sin abrir puertos.
- Cuando no es posible un camino directo, el tráfico recurre a la red Steam Datagram Relay (SDR) de Valve.
- Hopline prueba primero la LAN/UPnP directa y luego su propio P2P. Steam arranca a la vez que el P2P con un presupuesto de 25 s; un camino P2P directo tiene prioridad. Si el P2P solo llegó al anfitrión a través de un repetidor, Hopline espera a Steam y lo usa cuando se conecta, y si Steam no lo consigue, se queda en el repetidor.

## Requisitos

- **Hopline 1.1.0 o posterior** (API de transporte v1).
- Steam instalado, **en ejecución y con sesión iniciada** en el anfitrión y en cada invitado que quiera conectarse a través de Steam, cada uno con su propia cuenta de Steam. Un mundo puede tener muchos jugadores: cada ruta de Steam enlaza a un invitado con el anfitrión, así que el anfitrión necesita Steam abierto y cada invitado que quiera usar Steam también. Los jugadores sin Steam siguen usando las demás rutas de Hopline.
- Java de 64 bits (lo habitual para Minecraft).
- Hay rutas compatibles para Windows, Linux (Steam nativo; Flatpak puede no funcionar) y macOS. De momento solo se ha probado en Windows.

## App ID 480 ("Spacewar")

Hopline Steam usa el ID de aplicación pública de pruebas de Steam, el **480** ("Spacewar"). Mientras un mundo se comparte o se une a él a través de Steam, Steam muestra al jugador jugando a **"Spacewar"**. Es lo esperado y no tiene consecuencia alguna.

## Sin bibliotecas de Steam incluidas

Hopline Steam **no** incluye ninguna biblioteca de Steam. Carga la biblioteca cliente de Steam que tu Steam instalado ya aporta (`steamclient64.dll` en Windows, `steamclient.so` en Linux, `steamclient.dylib` en macOS). Sin SDK de Steamworks, sin `steam_api`.

## Cómo usarlo

1. Instala **Hopline 1.1.0 o posterior** y **Hopline Steam** en el anfitrión y en cada invitado que quiera usar Steam. Elige el jar de tu cargador:

   | Cargador | Minecraft | Jar |
   |---|---|---|
   | Fabric | 1.16.5, 1.18.2, 1.19.2, 1.20.1 y posteriores | `hopline-steam-<versión>-fabric.jar` |
   | NeoForge | 1.21.1 y posteriores | `hopline-steam-<versión>-neoforge.jar` |
   | Forge | 1.20.1 | `hopline-steam-<versión>-forge.jar` |
   | Forge | 1.16.5, 1.18.2 y 1.19.2 | `hopline-steam-<versión>-forge-1.16.5-1.19.2.jar` |
   | Forge | 1.12.2 | `hopline-steam-<versión>-forge-1.12.2.jar` |

2. El anfitrión abre el mundo a sus amigos con el botón **"Invite friends"** de Hopline. La pantalla de invitación muestra la línea **"Steam: ready"** (o el motivo, como "Steam not running", si Steam no está disponible).
3. El código de invitación contiene además una entrada de Steam.
4. El amigo pega el código en **Multijugador → Conexión directa**, como siempre. Hopline prueba primero la LAN/UPnP directa y luego su propio P2P. Steam arranca a la vez que el P2P con un presupuesto de 25 s; un camino P2P directo tiene prioridad. Si el P2P solo llegó al anfitrión a través de un repetidor, Hopline espera a Steam y lo usa cuando se conecta.

## Avisos de repetidor lento

Cuando una sesión va por un repetidor lento, Hopline pide consejo al complemento. A un invitado sin Steam se le indica que abra Steam y vuelva a unirse; a un invitado con Steam cuyo anfitrión no lo tiene, que pida al anfitrión que abra Steam; y un anfitrión sin Steam ve en la pantalla de estado de Hopline una sección con los jugadores que están en el repetidor lento. Para no volver a mostrar estos avisos: `/hopline hint off steam`.

## Chat de voz

Simple Voice Chat y Plasmo Voice también van por Steam cuando la partida va por Steam. El anfitrión anuncia sus servidores de voz en la invitación; un invitado con el mismo mod de voz abre su propia conexión de Steam para la voz, con entrega no fiable y de baja latencia, en el mismo puerto UDP local que espera el mod. Si ese puerto está ocupado en el PC del invitado, la voz de ese mod no usa Steam y la partida sigue igual. La pantalla de estado de Hopline muestra el puente de voz.

## Privacidad

- La entrada de Steam de la invitación contiene el **SteamID64** del anfitrión y un token aleatorio por sesión; solo quien tenga la invitación puede conectarse.
- Por defecto, Steam decide, según la configuración de Steam del propio jugador, si una conexión directa puede compartir direcciones IP. En caso contrario, el tráfico pasa por los repetidores de Valve, que ocultan las IP.
- Avanzado: la opción de JVM `-Dhopline.steam.ice=6` permite conexiones directas por direcciones privadas y públicas (`0` = nunca).

## Opciones

- `-Dhopline.steam=off` desactiva la ruta de Steam (el complemento sigue instalado pero no ofrece ninguna entrada de Steam).
- `-Dhopline.steam.rate=<KB/s>` fija la velocidad de envío de Steam en KB/s (por defecto 2048 = 2 MiB/s).

## Opciones de prueba

- `-Dhopline.transports=steam` en el invitado hace que Hopline pruebe únicamente el transporte de Steam (útil para probar este complemento por separado).

## Nota sobre los términos

La documentación de SDR de Valve describe la red de repetidores para juegos distribuidos en Steam; este complemento usa la aplicación pública de pruebas 480 y es opcional. Úsalo bajo tu propio criterio.

## Compilación

```sh
./gradlew build -Phopline.repo=<ruta a un build/repositorio de Hopline>
```

Hopline Steam se compila contra la API de transporte v1 de Hopline. Publica antes Hopline en un repositorio local: en una copia de Hopline, `./gradlew :1.16.5-fabric:publishToMavenLocal` (la versión que indica `gradle.properties`). Los jars quedan en `build/libs/`.

## Licencia

MIT — consulta [LICENSE](LICENSE). Los jars para Forge de 1.12.2 a 1.19.2 incluyen además parte de la biblioteca estándar de Kotlin ([avisos](THIRD_PARTY_NOTICES.md)).

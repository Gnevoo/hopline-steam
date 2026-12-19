# Hopline Steam

**[English](README.md)**

**Hopline Steam no está afiliado con Valve Corporation ni cuenta con su aprobación o patrocinio. Steam y el logotipo de Steam son marcas comerciales de Valve Corporation.**

Hopline Steam es un complemento opcional para [Hopline](https://github.com/Gnevoo/hopline), el mod cliente para Fabric y NeoForge que permite que tus amigos se unan a tu mundo de un jugador con un código de invitación (`hop1:...`) — por LAN, UPnP, el propio P2P de Hopline con hole punching y repetidores públicos.

Hopline Steam añade un transporte **"steam"**: conexiones P2P de Steam con cruce de NAT, además de la red Steam Datagram Relay (SDR) de Valve cuando no es posible un camino directo. Es opcional (opt-in) y no cambia el funcionamiento de Hopline sin él.

Hopline Steam **requiere tener Hopline instalado**. En Fabric también se necesita Fabric Language Kotlin; en NeoForge, Kotlin for Forge (Hopline los necesita de todos modos).

## Cómo funciona

- Las conexiones P2P de Steam se encargan de cruzar el NAT, así que tus amigos pueden conectarse sin abrir puertos.
- Cuando no es posible un camino directo, el tráfico recurre a la red Steam Datagram Relay (SDR) de Valve.
- Hopline prueba los transportes en orden: primero LAN/UPnP directo, luego su propio P2P, después Steam y solo al final su repetidor público.

## Requisitos

- Steam instalado, **en ejecución y con sesión iniciada en AMBOS ordenadores** (anfitrión e invitado), con **dos cuentas de Steam distintas**.
- Java de 64 bits (lo habitual para Minecraft).
- Hay rutas compatibles para Windows, Linux (Steam nativo; Flatpak puede no funcionar) y macOS. De momento solo se ha probado en Windows.

## App ID 480 ("Spacewar")

Hopline Steam usa el ID de aplicación pública de pruebas de Steam, el **480** ("Spacewar"). Mientras un mundo se comparte o se une a él a través de Steam, Steam muestra al jugador jugando a **"Spacewar"**. Es lo esperado y no tiene consecuencia alguna.

## Sin bibliotecas de Steam incluidas

Hopline Steam **no** incluye ninguna biblioteca de Steam. Carga la biblioteca cliente de Steam que tu Steam instalado ya aporta (`steamclient64.dll` en Windows, `steamclient.so` en Linux, `steamclient.dylib` en macOS). Sin SDK de Steamworks, sin `steam_api`.

## Cómo usarlo

1. Instala **Hopline** y **Hopline Steam** en ambos ordenadores. El jar se llama `hopline-steam-<versión>-fabric.jar` o `hopline-steam-<versión>-neoforge.jar`; hay un solo jar para todas las versiones de Minecraft compatibles con ese cargador (Fabric 1.20.1 y posteriores, NeoForge 1.21.1 y posteriores).
2. El anfitrión abre el mundo a sus amigos con el botón **"Invite friends"** de Hopline. La pantalla de invitación muestra la línea **"Steam: ready"** (o "Steam not running" si Steam no está disponible).
3. El código de invitación contiene además una entrada de Steam.
4. El amigo pega el código en **Multijugador → Conexión directa**, como siempre. Hopline prueba primero la LAN/UPnP directa, luego su propio P2P, después Steam y solo al final su repetidor público.

## Privacidad

- La entrada de Steam de la invitación contiene el **SteamID64** del anfitrión y un token aleatorio por sesión; solo quien tenga la invitación puede conectarse.
- Por defecto, Steam decide, según la configuración de Steam del propio jugador, si una conexión directa puede compartir direcciones IP. En caso contrario, el tráfico pasa por los repetidores de Valve, que ocultan las IP.
- Avanzado: la opción de JVM `-Dhopline.steam.ice=6` permite conexiones directas por direcciones privadas y públicas (`0` = nunca).

## Opciones de prueba

- `-Dhopline.transports=steam` en el invitado hace que Hopline pruebe únicamente el transporte de Steam (útil para probar este complemento por separado).

## Nota sobre los términos

La documentación de SDR de Valve describe la red de repetidores para juegos distribuidos en Steam; este complemento usa la aplicación pública de pruebas 480 y es opcional. Úsalo bajo tu propio criterio.

## Compilación

```sh
./gradlew build -Phopline.repo=<ruta a un build/repositorio de Hopline>
```

Hopline se publica con `./gradlew publish`. Las salidas son `build/libs/hopline-steam-<versión>-fabric.jar` y `build/libs/hopline-steam-<versión>-neoforge.jar`.

## Licencia

MIT — consulta [LICENSE](LICENSE).

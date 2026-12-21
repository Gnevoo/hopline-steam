# Hopline Steam 1.0.0 — datos de la ficha (Modrinth y CurseForge)

Discord: https://discord.gg/bYCJXYBxtj · Ko-fi: https://ko-fi.com/lxgnzlz05

## Datos básicos

| Campo | Valor |
|---|---|
| Nombre | Hopline Steam |
| Slug / URL | `hopline-steam` |
| Resumen corto (Modrinth, máx. 256) | Optional add-on for Hopline: connects friends through Steam's P2P and relay network when the usual routes fail, for smoother play. Uses your installed Steam (unofficial app ID 480, Spacewar). |
| Resumen corto (CurseForge, máx. 150) | Hopline add-on: connect friends through Steam's P2P and relay network when other routes fail. Needs Steam running. |
| Icono | `release/hopline-steam-logos/hopline-steam-logo-512.png` (en el mod: `assets/hopline_steam/icon.png`, 128 px) · Banner: `docs/banner@2x.png` |
| Licencia | MIT |
| Lado | Cliente: obligatorio (anfitrión y cada invitado que quiera usar Steam) · Servidor: no se usa |
| Loaders | Fabric, NeoForge |
| Versiones de Minecraft | Las mismas que Hopline 1.1.0: 1.20.1 (solo Fabric), 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, 26.4.1 (solo Fabric). Un solo jar por loader sirve para todas. |
| Canal | Release (estable), versión 1.0.0 |
| Archivos | `hopline-steam-1.0.0-fabric.jar`, `hopline-steam-1.0.0-neoforge.jar` |

## Categorías

- **Modrinth:** Social, Utility.
- **CurseForge:** Server Utility, Utility & QoL.

## Dependencias (marcar como obligatorias)

| Loader | Dependencia |
|---|---|
| Fabric | Hopline (>= 1.1.0), Fabric Language Kotlin |
| NeoForge | Hopline (>= 1.1.0), Kotlin for Forge |

Fabric API no hace falta para este complemento (Hopline sí la pide).

## Enlaces

| Campo | Enlace |
|---|---|
| Discord | https://discord.gg/bYCJXYBxtj |
| Ko-fi | https://ko-fi.com/lxgnzlz05 |
| Código fuente | https://github.com/Gnevoo/hopline-steam |
| Incidencias | https://github.com/Gnevoo/hopline-steam/issues |
| Wiki / docs | https://github.com/Gnevoo/hopline-steam/wiki |

## Antes de publicar

- No usar el nombre ni los logotipos de Steam/Valve en el icono o las capturas de forma que parezca oficial.
- Mantener el aviso de "no afiliado con Valve" al principio de la descripción.
- Probar en juego anfitrión e invitado en PCs distintos con cuentas de Steam distintas (`TESTING.md`).

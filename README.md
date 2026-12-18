# CaribbeanPR

Aplicación IPTV para **Android, tablets y Android TV / Google TV**, hecha en Kotlin con Jetpack Compose y ExoPlayer (Media3).
Diseño premium con fondo negro, azul eléctrico y violeta.

> CaribbeanPR solo reproduce **las fuentes y cuentas que tú configuras** (tus listas M3U, tu cuenta Xtream Codes, tu TorBox o tu Real-Debrid). No incluye canales ni contenido, y no busca contenido en sitios de terceros.

## Funciones

| Área | Qué incluye |
|---|---|
| **Reproductor** | ExoPlayer Media3: HLS, MPEG-DASH, MP4 y TS. Pistas de audio, subtítulos, velocidad, relación de aspecto, gestos de brillo y volumen, continuar donde lo dejaste, reconexión automática y control remoto de TV (Menú = aspecto). |
| **IPTV** | Listas M3U/M3U8 por URL o archivo, Xtream Codes (TV, películas y series con episodios), guía EPG XMLTV (también .gz), categorías, búsqueda, favoritos, historial y actualización manual o programada. |
| **TMDB** | **Todos los catálogos**: tendencias del día y de la semana, listas oficiales, Netflix, Prime Video, Disney+, Max, Apple TV+, Paramount+, Hulu, Peacock, ViX y Crunchyroll, en español, México, Puerto Rico, coreanas, anime, clásicos, aclamadas y **todos los géneros**, con «Ver todo» y carga infinita. También populares, mejor valoradas, fichas con sinopsis, géneros, reparto, temporadas, episodios y recomendaciones. «Buscar en mis listas» localiza el título en tus fuentes. |
| **TorBox** | API key cifrada, estado de la cuenta, lista de descargas, añadir enlaces magnet propios, eliminar y reproducir archivos. |
| **Real-Debrid** | Inicio de sesión con código de dispositivo (OAuth, con renovación automática) o token privado. Torrents, descargas y desrestricción de enlaces propios. |
| **Addons** | Torrentio, Comet y Magnetar ya configurados en **español latino** (primero 🇲🇽 Latino y luego 🇪🇸 Español), cada uno en tres variantes: **TorBox**, **Real-Debrid** y **solo torrents**. Las fuentes **solo torrent se reproducen dentro de la app** con el motor de torrents incluido (sin apps externas). Fuentes con insignias de colores: ⚡ en caché, 4K/1080p, HDR/DV, idioma, códec, audio, tamaño, seeders y fuente. También admite addons propios por URL. |
| **Calificaciones** | Pósters **RPDB** con notas impresas (clave gratuita incluida o la tuya) y **Rotten Tomatoes**, IMDb y Metacritic en cada ficha (vía OMDb). |
| **Ajustes** | General, Reproductor, Cuentas, Listas y Sistema (versión, compilación, diagnóstico y registro de errores). |
| **ACTUALIZAR APLICACIÓN** | Consulta GitHub Releases, compara versiones, muestra novedades y tamaño, descarga, verifica SHA-256 y paquete, y abre el instalador de Android (siempre pide confirmación). |
| **Acciones rápidas** | Actualizar listas IPTV, actualizar EPG, actualizar metadatos TMDB, limpiar caché y comprobar conexiones. |

## Instalación en Google TV / Android TV

1. En GitHub, abre **Releases** y descarga `CaribbeanPR.apk` de la última versión.
2. Pásalo al TV, por ejemplo con *Downloader* o *Send Files to TV*, o con un USB.
3. Permite **Instalar apps desconocidas** para la app que uses y abre el APK.
4. Abre CaribbeanPR, entra en **Ajustes › Listas** y añade tu lista o tu cuenta Xtream.
5. Opcional: en **Ajustes › Cuentas**, añade tu clave de TMDB (gratis en themoviedb.org), TorBox o Real-Debrid.

Las siguientes versiones se instalan desde la app con **Ajustes › ACTUALIZAR APLICACIÓN**.

## Cómo se compila

Cada `push` a `main` ejecuta GitHub Actions (`.github/workflows/build.yml`), que:

1. ejecuta las pruebas unitarias (`testDebugUnitTest`);
2. compila `:app:assembleRelease` con la versión `1.0.<número de ejecución>`;
3. publica una Release `v1.0.N` con `CaribbeanPR.apk` y `CaribbeanPR.apk.sha256`.

En local, con Android Studio Ladybug o más nuevo y JDK 17:

```bash
./gradlew testDebugUnitTest
./gradlew :app:assembleRelease
```

### Firma

No hace falta configurar nada. La primera compilación crea una llave fija y GitHub Actions la guarda en su caché privada (no está en el código). Todas las versiones siguientes se firman con esa misma llave, así **ACTUALIZAR APLICACIÓN** instala encima sin desinstalar. Un trabajo programado dos veces por semana evita que GitHub borre esa caché.

Opcional, para tenerla de forma permanente: si defines los secretos `CPR_KEYSTORE_BASE64`, `CPR_STORE_PASSWORD`, `CPR_KEY_ALIAS` y `CPR_KEY_PASSWORD`, se usan esos en lugar de la caché.

## Arquitectura

Proyecto multimódulo con Clean Architecture: cada integración es un módulo independiente y la interfaz solo habla con repositorios.

```
app/         Interfaz Compose (pantallas, navegación lateral, ajustes), inyección manual y Playback
core/        Datos (Room), dominio (modelos, Outcome), ajustes (DataStore), seguridad (SecureStore cifrado), red y registro de errores
addons/      Addons tipo Stremio: Torrentio, Comet y Magnetar (latino), lector de fuentes e insignias
torrent/     Motor de torrents interno (libtorrent4j) y servidor HTTP local para ExoPlayer
player/      PlayerActivity con ExoPlayer Media3, independiente del resto
iptv/        Lector M3U, cliente Xtream Codes, lector XMLTV, repositorio y actualización programada (WorkManager)
tmdb/        API TMDB v3 con Retrofit
torbox/      API TorBox con Retrofit
realdebrid/  API Real-Debrid: OAuth de dispositivo, token privado y renovación automática
updater/     Actualizador desde GitHub Releases con verificación SHA-256 y FileProvider
```

| Capa pedida | Dónde está |
|---|---|
| `data/` | `core/.../data` (Room: entidades y DAO) y repositorios de cada módulo |
| `domain/` | `core/.../Outcome.kt` y modelos (`ContentKind`, entidades) |
| `security/` | `core/.../security/SecureStore.kt` |
| `settings/` | `core/.../settings` (datos) y `app/.../ui/settings` (pantallas) |
| `ui/` | `app/.../ui` |

## Seguridad

- No hay claves de API en el código: el usuario las introduce y se guardan con **EncryptedSharedPreferences** (AES-256, Android Keystore).
- La contraseña de Xtream nunca se guarda en la base de datos. Las URL con credenciales se generan solo al reproducir.
- El registro de errores oculta automáticamente `password=`, `token=`, `api_key=`, cabeceras `Bearer` y rutas `/live/usuario/clave/`.
- Las API usan HTTPS. Se permite HTTP solo porque muchas listas IPTV de los proveedores lo usan.
- Las actualizaciones se verifican con SHA-256 y nombre de paquete, y nunca se instalan en silencio.

## Pruebas

- `core`: ocultación de credenciales en el registro (`ErrorLogTest`).
- `iptv`: lector M3U y clasificación (`M3uParserTest`), fechas XMLTV con zona horaria (`XmltvTimeTest`).
- `updater`: comparación de versiones (`VersionComparatorTest`).

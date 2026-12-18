# torrent
Motor de torrents dentro de la app (libtorrent vía libtorrent4j).
- `TorrentEngine`: obtiene los metadatos del magnet, elige el archivo (el de la fuente o el video más grande), descarga en orden con prioridad al inicio y al final del archivo, y espera un búfer antes de reproducir.
- `LocalStreamServer`: servidor HTTP en 127.0.0.1 con soporte de Range que entrega el archivo a ExoPlayer y espera cada pieza que falte.
- Al cerrar el reproductor se detiene el torrent y se borra lo descargado.

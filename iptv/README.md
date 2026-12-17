# iptv
- `M3uParser`: lee #EXTM3U, #EXTINF (tvg-id, tvg-logo, group-title), #EXTGRP y url-tvg, línea a línea.
- `XtreamClient`: player_api.php (login, categorías, streams, VOD, series y get_series_info).
- `XmltvParser`: guía XMLTV con ventana de 6 h atrás y 48 h adelante.
- `IptvRepository`: alta, edición y borrado de listas, actualización, EPG y resolución de URL de reproducción.
- `RefreshWorker` / `IptvScheduler`: actualización programada con WorkManager.

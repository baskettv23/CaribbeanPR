# addons
Área de addons con el protocolo de Stremio (manifest y /stream/{type}/{id}.json).
- `AddonUrls`: Torrentio, Comet y Magnetar preconfigurados en español latino, cada uno con TorBox, con Real-Debrid y solo torrents.
- `StreamParser`: lee calidad (4K/1080p…), HDR/DV, códec, audio, tamaño, seeders, idioma (🇲🇽/🇪🇸), caché ⚡ del debrid y fuente, y genera insignias a colores.
- `AddonRepository`: consulta en paralelo los addons activos, admite addons propios por URL y guarda las URL con claves cifradas.


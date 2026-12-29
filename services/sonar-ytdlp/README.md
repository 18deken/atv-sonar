# SONAR yt-dlp Audio API

Servicio externo en Python para que SONAR solicite metadatos y una URL temporal de un formato de audio público compatible. El servicio no descarga ni almacena canciones: devuelve una URL de reproducción de corta duración y los encabezados HTTP necesarios para el reproductor.

## Endpoints

- `GET /health` — health check sin autenticación.
- `POST /v1/audio/resolve` — requiere `Authorization: Bearer $SONAR_YTDLP_API_KEY`.

Request:

```json
{
  "url": "https://www.youtube.com/watch?v=VIDEO_ID"
}
```

Response (campos representativos):

```json
{
  "id": "VIDEO_ID",
  "title": "Track title",
  "duration": 213,
  "audio": {
    "url": "https://temporary-media-url.example/...",
    "mime_type": "audio/webm",
    "ext": "webm",
    "abr": 128,
    "asr": 48000,
    "http_headers": {}
  },
  "expires_at": null
}
```

La URL que devuelve el extractor es temporal; SONAR debe resolverla de nuevo cuando falle o expire. No guardar URLs firmadas en KV ni en la biblioteca.

## Ejecutar localmente

```bash
cd services/sonar-ytdlp
python -m venv .venv
# Linux/macOS: source .venv/bin/activate
# Windows: .venv\\Scripts\\activate
pip install -r requirements.txt
export SONAR_YTDLP_API_KEY="replace-with-a-long-random-secret"
uvicorn app:app --host 0.0.0.0 --port 8080
```

En Windows PowerShell, configura la variable con:

```powershell
$env:SONAR_YTDLP_API_KEY = "replace-with-a-long-random-secret"
```

## Contenedor

```bash
docker build -t sonar-ytdlp services/sonar-ytdlp
docker run --rm -p 8080:8080 -e SONAR_YTDLP_API_KEY="replace-with-a-long-random-secret" sonar-ytdlp
```

## Integración con Cloudflare Worker

Configura dos secretos/variables en el Worker `sonar`:

- `YTDLP_API_URL`: URL HTTPS base del servicio externo.
- `YTDLP_API_KEY`: el mismo secreto configurado como `SONAR_YTDLP_API_KEY` en el servidor.

El Worker debe llamar a `POST ${YTDLP_API_URL}/v1/audio/resolve` con `Authorization: Bearer ${YTDLP_API_KEY}` y reenviar solo los campos necesarios a la webapp. Nunca incluir la clave en JavaScript del navegador.

## Seguridad y uso responsable

- Solo acepta URLs HTTPS públicas de YouTube; no admite playlists, directos, cookies, credenciales, proxies ni opciones para saltar restricciones.
- No intenta acceder a contenido privado, protegido por DRM o sujeto a controles de acceso.
- Limita el servicio a solicitudes autorizadas con un secreto compartido. En producción, añade rate limiting en el proxy/host, límites de concurrencia y métricas.
- Usa el servicio únicamente con contenido que tengas derecho a reproducir y de acuerdo con los términos aplicables del proveedor.

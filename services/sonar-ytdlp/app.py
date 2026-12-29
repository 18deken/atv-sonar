import os
import re
import time
from typing import Any
from urllib.parse import parse_qs, urlparse

import httpx
import yt_dlp
from fastapi import FastAPI, Header, HTTPException
from fastapi.concurrency import run_in_threadpool
from fastapi.responses import StreamingResponse
from pydantic import BaseModel, Field

API_KEY = os.environ.get("SONAR_YTDLP_API_KEY", "")
MAX_URL_LENGTH = 2048

app = FastAPI(title="SONAR yt-dlp Audio API", version="1.0.0")


class ResolveRequest(BaseModel):
    url: str = Field(min_length=1, max_length=MAX_URL_LENGTH)


def validate_video_url(value: str) -> str:
    parsed = urlparse(value.strip())
    host = (parsed.hostname or "").lower().removeprefix("www.")
    allowed = host in {"youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be"}
    if parsed.scheme != "https" or not allowed:
        raise HTTPException(status_code=400, detail="Only public YouTube video URLs are supported")
    if host == "youtu.be" and not parsed.path.strip("/"):
        raise HTTPException(status_code=400, detail="A video ID is required")
    return value.strip()


def choose_audio_format(info: dict[str, Any]) -> dict[str, Any] | None:
    candidates = info.get("formats") or []
    audio_only = [f for f in candidates if f.get("url") and f.get("acodec") not in (None, "none") and f.get("vcodec") == "none"]
    if not audio_only:
        requested = info.get("requested_formats") or []
        audio_only = [f for f in requested if f.get("url") and f.get("acodec") not in (None, "none") and f.get("vcodec") == "none"]
    if not audio_only:
        return None
    # Preferir AAC/m4a (itag 140): YouTube deja reproducir esa URL desde el dispositivo del usuario,
    # mientras que la de webm/opus (itag 251) suele quedar ligada a la IP del servidor y responde 403.
    # Además m4a funciona en todos los navegadores, incluido Safari en iPhone.
    m4a = [f for f in audio_only if f.get("ext") == "m4a" or str(f.get("acodec") or "").startswith("mp4a")]
    pool = m4a or audio_only
    return max(pool, key=lambda f: (f.get("abr") or 0, f.get("asr") or 0, f.get("filesize") or 0))


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok", "service": "sonar-ytdlp", "format": "m4a-first"}


@app.post("/v1/audio/resolve")
def resolve_audio(payload: ResolveRequest, authorization: str | None = Header(default=None)) -> dict[str, Any]:
    if not API_KEY:
        raise HTTPException(status_code=503, detail="Service authentication is not configured")
    if authorization != f"Bearer {API_KEY}":
        raise HTTPException(status_code=401, detail="Unauthorized")

    video_url = validate_video_url(payload.url)
    options = {
        "quiet": True,
        "no_warnings": True,
        "noplaylist": True,
        "skip_download": True,
        "format": "bestaudio[ext=m4a]/bestaudio/best",
        "extract_flat": False,
        "socket_timeout": 15,
        "retries": 1,
        "fragment_retries": 1,
    }

    try:
        with yt_dlp.YoutubeDL(options) as ydl:
            info = ydl.extract_info(video_url, download=False)
    except yt_dlp.utils.DownloadError:
        raise HTTPException(status_code=422, detail="yt-dlp could not resolve this public video") from None
    except Exception:
        raise HTTPException(status_code=502, detail="The media provider could not be reached") from None

    if not info or info.get("is_live"):
        raise HTTPException(status_code=422, detail="Live streams are not supported")

    audio = choose_audio_format(info)
    if not audio:
        raise HTTPException(status_code=404, detail="No direct audio-only format is available")

    return {
        "id": info.get("id"),
        "title": info.get("title"),
        "duration": info.get("duration"),
        "thumbnail": info.get("thumbnail"),
        "extractor": info.get("extractor_key"),
        "audio": {
            "url": audio.get("url"),
            "mime_type": audio.get("mime_type") or audio.get("ext"),
            "ext": audio.get("ext"),
            "abr": audio.get("abr"),
            "asr": audio.get("asr"),
            "http_headers": audio.get("http_headers") or info.get("http_headers") or {},
            "expires_at": None,
        },
        "expires_at": None,
        "note": "Audio URL is temporary and must not be persisted. Resolve again when it expires.",
    }


# --- Transmisión: YouTube suele aceptar la dirección del audio solo desde la IP que la pidió,
# así que el audio pasa por este servidor en vez de abrirse directo en el teléfono. ---
VIDEO_ID = re.compile(r"[\w-]{11}")
_resolved: dict[str, tuple[float, str, dict[str, str]]] = {}


async def resolve_cached(vid: str, authorization: str | None, fresh: bool = False) -> tuple[str, dict[str, str]]:
    hit = _resolved.get(vid)
    if hit and not fresh and hit[0] > time.time():
        return hit[1], hit[2]
    data = await run_in_threadpool(resolve_audio, ResolveRequest(url=f"https://www.youtube.com/watch?v={vid}"), authorization)
    url, headers = data["audio"]["url"], data["audio"]["http_headers"]
    host = urlparse(url).hostname or ""
    if not host.endswith(".googlevideo.com"):
        raise HTTPException(status_code=502, detail="Unexpected media host")
    expire = int((parse_qs(urlparse(url).query).get("expire") or ["0"])[0])
    if len(_resolved) >= 300:
        _resolved.pop(next(iter(_resolved)))
    _resolved[vid] = (min(expire - 900 if expire else time.time() + 3600, time.time() + 4 * 3600), url, headers)
    return url, headers


@app.get("/v1/audio/stream/{vid}")
async def stream_audio(
    vid: str, range: str | None = Header(default=None), authorization: str | None = Header(default=None)
) -> StreamingResponse:
    if not API_KEY or authorization != f"Bearer {API_KEY}":
        raise HTTPException(status_code=401, detail="Unauthorized")
    if not VIDEO_ID.fullmatch(vid):
        raise HTTPException(status_code=400, detail="Invalid video ID")
    wanted = range if range and re.fullmatch(r"bytes=\d+-\d*", range) else "bytes=0-"
    client = httpx.AsyncClient(timeout=httpx.Timeout(20, read=60), follow_redirects=True)
    try:
        upstream = None
        for fresh in (False, True):
            url, headers = await resolve_cached(vid, authorization, fresh)
            upstream = await client.send(client.build_request("GET", url, headers={**headers, "Range": wanted}), stream=True)
            if upstream.status_code not in (403, 410):
                break
            await upstream.aclose()
        if upstream.status_code not in (200, 206, 416):
            await upstream.aclose()
            raise HTTPException(status_code=502, detail="The media provider refused the audio")
    except httpx.HTTPError:
        await client.aclose()
        raise HTTPException(status_code=502, detail="The media provider could not be reached") from None
    except HTTPException:
        await client.aclose()
        raise

    async def body():
        try:
            async for chunk in upstream.aiter_raw():
                yield chunk
        finally:
            await upstream.aclose()
            await client.aclose()

    out = {k: upstream.headers[k] for k in ("content-length", "content-range") if k in upstream.headers}
    out |= {"accept-ranges": "bytes", "cache-control": "no-store"}
    # Sin Range en la petición se responde 200 con el archivo completo
    status = upstream.status_code
    if not range and status == 206:
        status = 200
        out.pop("content-range", None)
    return StreamingResponse(body(), status_code=status, headers=out, media_type="audio/mp4")

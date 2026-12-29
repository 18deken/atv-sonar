import os
import re
from typing import Any
from urllib.parse import urlparse

import yt_dlp
from fastapi import FastAPI, Header, HTTPException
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

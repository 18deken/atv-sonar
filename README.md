<p align="center">
  <img src="app/src/main/res/drawable-nodpi/logo_sonar.png" alt="SONAR" width="320">
</p>

<h1 align="center">SONAR</h1>

<p align="center"><b>Tu música. Tu espacio. Tu sonido.</b></p>

<p align="center">
  <a href="https://github.com/18deken/atv-sonar/releases/latest"><img alt="Release" src="https://img.shields.io/github/v/release/18deken/atv-sonar?label=descargar&color=ff7a00"></a>
  <a href="https://github.com/18deken/atv-sonar/actions/workflows/build.yml"><img alt="Build" src="https://github.com/18deken/atv-sonar/actions/workflows/build.yml/badge.svg"></a>
  <img alt="Android 7+" src="https://img.shields.io/badge/Android-7.0%2B-3ddc84">
  <img alt="Licencia" src="https://img.shields.io/badge/licencia-GPL--3.0-blue">
</p>

SONAR es una aplicación de reproducción y gestión musical diseñada para ofrecer una experiencia completa, intuitiva y personalizada. Explora música, descubre artistas, organiza tu biblioteca y disfruta de tus canciones favoritas desde un solo lugar.

## Funciones principales

### 1. Descubrimiento musical
- Explora canciones, álbumes y artistas.
- Busca música por título, artista o álbum.
- Descubre nuevos contenidos musicales.
- Consulta perfiles y discografías de artistas.

### 2. Reproductor de música
- Reproducción de audio en línea y local.
- Reproducción en segundo plano.
- Controles desde la pantalla de bloqueo y notificaciones.
- Cola de reproducción personalizada.
- Modos aleatorio y repetición.
- Control de reproducción y navegación entre canciones.

### 3. Biblioteca musical
- Organiza tu colección de música.
- Explora canciones por artista, álbum y carpeta.
- Crea y administra playlists personalizadas.
- Guarda tus canciones favoritas.
- Gestiona tu colección desde una interfaz centralizada.

### 4. Letras de canciones
- Visualización de letras.
- Sincronización de letras con la reproducción.
- Compatibilidad con archivos LRC.
- Editor integrado para modificar y ajustar letras.

### 5. Descargas musicales
- Descarga de canciones para reproducción local.
- Administrador de descargas.
- Seguimiento del progreso.
- Gestión de descargas pendientes y completadas.
- Reintento y cancelación de descargas.

### 6. Personalización
- Personalización de portadas de álbumes.
- Fotografías y perfiles de artistas.
- Gestión de imágenes musicales.
- Edición de etiquetas y metadatos.
- Organización personalizada de la biblioteca.

### 7. Experiencia inteligente
- Identificación y búsqueda de coincidencias musicales.
- Integración de contenido en línea con la biblioteca local.
- Almacenamiento en caché para mejorar la continuidad de reproducción.
- Gestión automática de contenido musical.

## Una experiencia musical completa

SONAR reúne descubrimiento, reproducción, organización y personalización en una sola aplicación.

**Descubre. Reproduce. Organiza. Disfruta.**

---

## Descargar e instalar

1. Entra a **[Releases](https://github.com/18deken/atv-sonar/releases/latest)**.
2. Descarga el APK de tu teléfono:
   - `SONAR-x.y.z-arm64-v8a.apk` — casi todos los teléfonos actuales.
   - `SONAR-x.y.z-armeabi-v7a.apk` — teléfonos antiguos de 32 bits.
   - `SONAR-x.y.z-universal.apk` — funciona en cualquiera (más pesado).
3. Ábrelo y permite *instalar apps de origen desconocido* si Android lo pide.

Requiere Android 7.0 o superior.

## Compilar

El proyecto se compila con GitHub Actions:

- **Build** (`.github/workflows/build.yml`): en cada cambio a `main` corre las pruebas y genera un APK de prueba (pestaña *Actions*).
- **Release** (`.github/workflows/release.yml`): al subir una etiqueta `vX.Y.Z` —o desde *Actions › Release › Run workflow*— compila el APK release, lo firma con la llave del proyecto y publica el Release con sus notas (`docs/releases/vX.Y.Z.md`).

La firma usa estos secretos del repositorio (*Settings › Secrets and variables › Actions*):
`SONAR_KEYSTORE_BASE64`, `SONAR_KEYSTORE_PASSWORD`, `SONAR_KEY_ALIAS`, `SONAR_KEY_PASSWORD`.

Para compilar en tu computadora: JDK 17 y Android SDK 36, luego `./gradlew :app:assembleDebug`.

## Uso responsable

SONAR usa el catálogo público de Deezer para identificar canciones y obtiene el audio en línea mediante [yt-dlp](https://github.com/yt-dlp/yt-dlp). Úsala solo con contenido que tengas derecho a reproducir o descargar, y respeta los términos de cada servicio y las leyes de tu país. SONAR no está afiliada a Deezer, YouTube ni Google.

## Licencia

SONAR se distribuye bajo la licencia **GPL-3.0** (ver [LICENSE](LICENSE)), porque incluye componentes con esa licencia. Ver [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) para los créditos de terceros.

---

<p align="center"><b>SONAR — El sonido de tu música.</b><br><sub>Un proyecto de ATV</sub></p>

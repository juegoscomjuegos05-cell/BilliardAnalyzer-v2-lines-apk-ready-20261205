# Billiard Analyzer

Aplicación Android completa para análisis visual de bolas de billar mediante captura de pantalla autorizada (MediaProjection), servicio en primer plano, detección de bolas y panel flotante.

## Mejoras aplicadas (v1.2 – OpenCV)

- **OpenCV real** integrado (`org.opencv:opencv:4.10.0`).
- Detección con **HoughCircles** + máscara HSV para excluir la mesa verde.
- Fallback automático al detector puro Android si OpenCV no carga.
- Inicialización de OpenCV en el servicio.

## Mejoras aplicadas (v1.1)

- **BallDetector**: clasificación HSV, clustering tipo DBSCAN, filtros de tamaño/confianza y Non-Maximum Suppression.
- **MathEngine**: sugerencias de tiro con ángulo de dirección, distancia, ángulo de corte aproximado y dificultad (Fácil/Medio/Difícil).
- **Panel flotante**: layout más claro, resumen, lista de sugerencias y colisiones cercanas.
- Corrección de reciclado de bitmaps intermedios para reducir presión de memoria.

## Características

- **Foreground Service** con notificación permanente y acciones Pausar / Reanudar / Detener
- **MediaProjection** – solo captura con permiso explícito del usuario
- Detección de bolas (implementación pura Android lista para sustituir por OpenCV)
- Motor matemático básico (ángulos y proximidad)
- **Panel flotante** arrastrable (requiere permiso SYSTEM_ALERT_WINDOW)
- Optimizado para bajo consumo (≈10 FPS)
- Sin almacenamiento de capturas, sin inyección de eventos

## Requisitos

- Android 8.0 (API 26) o superior
- Android Studio Hedgehog o más reciente (recomendado)
- JDK 17

## Cómo compilar

```bash
./gradlew assembleDebug
```

El APK se genera en:

```
app/build/outputs/apk/debug/app-debug.apk
```

## GitHub Actions

El workflow `.github/workflows/build-apk.yml` genera automáticamente un APK de depuración en cada push a `main`/`master` y permite descarga del artefacto.

## Estructura del proyecto

```
BilliardAnalyzer/
├── app/
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/main/
│       ├── AndroidManifest.xml
│       ├── java/com/example/billiardanalyzer/
│       │   ├── MainActivity.kt
│       │   ├── analysis/
│       │   │   ├── BallDetector.kt
│       │   │   └── MathEngine.kt
│       │   ├── overlay/
│       │   │   └── FloatingPanel.kt
│       │   └── service/
│       │       └── VisualAnalysisService.kt
│       └── res/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle/
├── gradlew
└── .github/workflows/build-apk.yml
```

## Integración de OpenCV (opcional)

La detección actual es suficiente para compilar y probar. Para usar OpenCV oficial:

1. Descarga el SDK de OpenCV para Android.
2. Importa el módulo `opencv` en el proyecto.
3. Sustituye la implementación de `BallDetector` por una basada en `Mat`, `Imgproc.HoughCircles` y segmentación HSV.

## Privacidad

- Nunca se inicia captura sin el diálogo de MediaProjection.
- El servicio es visible (notificación).
- No se guardan imágenes en almacenamiento.
- No se simulan toques ni movimientos.

---

## Compilar desde un celular Android (sin PC)

Este proyecto incluye GitHub Actions para compilar el APK en la nube. El celular solo necesita un navegador y una cuenta de GitHub.

1. En GitHub crea un repositorio nuevo llamado `BilliardAnalyzer`.
2. Sube el contenido de esta carpeta al repositorio (no subas la carpeta contenedora `BilliardAnalyzer` dentro de otra carpeta con el mismo nombre).
3. Abre la pestaña **Actions** del repositorio y permite ejecutar workflows si GitHub lo solicita.
4. Entra al workflow **Build Debug APK** y pulsa **Run workflow**. También se ejecuta automáticamente al subir cambios a `main` o `master`.
5. Cuando termine en verde (**Success**), abre la ejecución y baja el artefacto **BilliardAnalyzer-debug**.
6. Descomprime el artefacto descargado y abre `app-debug.apk` para instalarlo. Si Android lo solicita, autoriza la instalación desde esa fuente.

El archivo generado es una compilación **debug** para pruebas. No es una versión publicada ni firmada para distribución en Play Store.

### Compilación local con Termux

La compilación local requiere JDK 17, Gradle y Android SDK con las plataformas/build-tools compatibles. Tener solo Termux no instala automáticamente el Android SDK; por eso, para compilar desde el celular sin configurar todo ese entorno, se recomienda el método de GitHub Actions anterior.

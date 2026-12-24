# Android

El proyecto Gradle contiene tres módulos. Su papel se describe en la [arquitectura](../docs/architecture/ARCHITECTURE.md).

- `core` es un módulo Kotlin/JVM sin Android: codec del protocolo v1 (`ProtocolCodec`),
  admisión de comandos con duplicados, `busy` y la ventana de 3 s (`CommandGate`) y
  `WorkoutTracker`, que lleva `rev` (solo sube con ejercicio, serie, fase o acciones) y
  construye el estado con la cuenta atrás corregida. Se prueba con `./gradlew :core:test`.
- `band-link` es Kotlin puro: la interfaz `BandLink`, el controlador de reconexión y un enlace simulado. No incluye el adaptador de Xiaomi.
- `hevy-source` es una biblioteca Android que depende de `core`.
- `app` ensambla el APK y depende de los otros dos módulos.

El esqueleto todavía carece de pantalla y de integraciones. El SDK de Xiaomi se incorporará en `band-link` según el ADR-0007.

## Compilar y ejecutar las pruebas

Usa JDK 17 o 21 y deja un JDK 17 disponible para el toolchain de Gradle. El SDK de Android debe tener la plataforma API 35 y Build Tools 36.0.0. Indica dónde está el SDK con `ANDROID_HOME` o con `sdk.dir` en `android/local.properties`.

Desde `android/` en Linux o macOS:

```sh
./gradlew test assembleDebug
```

Desde `android/` en PowerShell:

```powershell
.\gradlew.bat test assembleDebug
```

El resultado está en `app/build/outputs/apk/debug/app-debug.apk`. Gradle usa la firma de depuración estándar. CI ejecuta el mismo comando con JDK 17 y comprueba los permisos del APK.

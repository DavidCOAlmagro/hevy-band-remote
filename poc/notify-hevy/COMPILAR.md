# Compilar la versión privada (móvil y pulsera)

Solo para ensayos privados con datos sintéticos ([ADR-0002](../../docs/adr/0002-canal-pulsera.md)).
Nada de esto va a Git ni a la CI: se hace en **copias fuera del repositorio**. Las rutas
`<copia-privada>` son carpetas que tú eliges.

## Antes de empezar

- El AAR de Notify, el APK, el RPK, las firmas y los logs **no se suben nunca**.
- La app no pide `INTERNET` (ADR-0003). La versión pública no declara `system.interconnect`.
- No uses la versión privada con entrenamientos reales. Solo con la prueba de la
  [#34](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/34), con las condiciones del ADR-0002.

## Móvil

1. Copia la carpeta `android/` a `<copia-privada>\android`.
2. Coloca el AAR de Notify como indica `tools/README.md` (`fetch-xiaomi-sdk.ps1` verifica el SHA-256 y lo deja en `android/band-link/libs/`).
3. En `<copia-privada>\android\app\build.gradle.kts`, añade dentro de `dependencies`:

   ```kotlin
   implementation(files("../band-link/libs/xms-wearable-lib_1.4_release.aar"))
   ```

4. Copia estos tres archivos desde `poc/notify-hevy/android/`:
   - `NotifyBandLink.kt` y `WearableTransport.kt` a `<copia-privada>\android\app\src\main\java\io\github\davidcoalmagro\hevybandremote\bandlink\`
   - `PrivateHevyApplication.kt` a `<copia-privada>\android\app\src\main\java\io\github\davidcoalmagro\hevybandremote\`
5. En `<copia-privada>\android\app\src\main\AndroidManifest.xml`, cambia `android:name=".HevyRemoteApplication"` por `android:name=".PrivateHevyApplication"`.
6. Compila con JDK 17 y firma con tu identidad de depuración (ver [DEVELOPMENT.md](../../docs/setup/DEVELOPMENT.md)):

   ```powershell
   .\gradlew.bat :app:assembleDebug
   ```

7. Instala el APK con `adb install -r <ruta>\app-debug.apk`.

## Pulsera

1. Copia la carpeta `wearable/` a `<copia-privada>\wearable`.
2. Sustituye el canal por la versión privada:

   ```powershell
   Copy-Item poc\notify-hevy\vela\channel.js <copia-privada>\wearable\src\common\channel.js -Force
   ```

3. En `<copia-privada>\wearable\src\manifest.json`, añade en `features`: `{ "name": "system.interconnect" }`.
4. Compila como indica [wearable/README.md](../../wearable/README.md), con tu par de firma en `sign/debug/`.
5. Instala el RPK según el [ADR-0005](../../docs/adr/0005-instalacion-rpk.md).

## Comprobaciones

- `python tools/check_notify_demo.py <apk> <rpk> --build-tools <ruta>` valida la pareja (ver el [README del PoC](README.md)).
- En la pulsera, la página debe mostrar el canal y no «Sin canal».

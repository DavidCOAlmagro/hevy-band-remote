# Compilar la versión privada (móvil y pulsera)

Solo para ensayos privados con datos sintéticos ([ADR-0002](../../docs/adr/0002-canal-pulsera.md)).
Nada de esto va a Git ni a la CI: se hace en **copias fuera del repositorio**. Las rutas
`<copia-privada>` son carpetas que tú eliges.

## Antes de empezar

- El AAR de Notify, el APK, el RPK, las firmas y los logs **no se suben nunca**.
- El móvil y la pulsera tienen que llevar **el mismo paquete y la misma firma**; si no, Notify no los une.
  La pareja que funcionó usa el paquete `com.xiaomi.xms.wearable.demo`, y es el que exige `check_notify_demo.py`.
- Para actualizar sin desinstalar, usa la misma firma que la vez anterior y sube `versionCode` en los dos.
- La app no pide `INTERNET` (ADR-0003). La versión pública no declara `system.interconnect`.
- No uses la versión privada con entrenamientos reales. Solo con la prueba de la
  [#34](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/34), con las condiciones del ADR-0002.

## Móvil

1. Copia la carpeta `android/` a `<copia-privada>\android`.
2. Coloca el AAR **de Notify** en `<copia-privada>\android\band-link\libs\`. Se saca del proyecto de ejemplo de Notify
   (`xms-wearable-sdk/app/libs/`). No sirve el que baja `fetch-xiaomi-sdk.ps1`: se llama igual, pero es el de Xiaomi y se
   conecta a Mi Fitness. Compruébalo con `Get-FileHash`; el de Notify es
   `173220d1e000e3d968e9bf2119bd2837bdd125919cdfdbc881af894c88589278`.
   `WearableTransport.kt` usa nombres internos de ese AAR (`d`, `e`, `f`, `i`, `l`): si cambia el archivo, revísalos.
3. En `<copia-privada>\android\app\build.gradle.kts`, pon `applicationId = "com.xiaomi.xms.wearable.demo"` (el
   `namespace` no se toca), sube `versionCode` y añade dentro de `dependencies`:

   ```kotlin
   implementation(files("../band-link/libs/xms-wearable-lib_1.4_release.aar"))
   ```

4. Copia estos cinco archivos desde `poc/notify-hevy/android/`:
   - `NotifyBandLink.kt`, `RestEnd.kt`, `WearableTransport.kt` y `WorkoutStart.kt` a `<copia-privada>\android\app\src\main\java\io\github\davidcoalmagro\hevybandremote\bandlink\`
   - `PrivateHevyApplication.kt` a `<copia-privada>\android\app\src\main\java\io\github\davidcoalmagro\hevybandremote\`
5. En `<copia-privada>\android\app\src\main\AndroidManifest.xml`, cambia `android:name=".HevyRemoteApplication"` por `android:name=".PrivateHevyApplication"`.
   Las consultas de visibilidad de Hevy y Notify ya vienen en el manifiesto.
   Copia también los tres archivos de `poc/notify-hevy/android/test/` a la carpeta de pruebas `bandlink` de `app`.
6. Compila con JDK 17 (ver [DEVELOPMENT.md](../../docs/setup/DEVELOPMENT.md)):

   ```powershell
   .\gradlew.bat clean :app:testDebugUnitTest :app:assembleRelease
   ```

   Lanza una sola compilación a la vez: dos en paralelo sobre la misma copia dejaron un APK sin su pantalla principal.

   Usa `assembleRelease`: un APK de depuración deja inspeccionar la app desde un PC con la depuración USB autorizada. Si Gradle
   falla, para ahí: en `outputs` puede quedar el APK de la vez anterior.

7. Gradle deja `app-release-unsigned.apk` sin firmar. Firma el APK con el mismo
   par `private.pem` y `certificate.pem` que usa el RPK, y borra después el `.pk8`:

   ```powershell
   openssl pkcs8 -topk8 -nocrypt -inform PEM -outform DER -in private.pem -out private.pk8
   ```

   ```powershell
   & "<sdk>\build-tools\<versión>\apksigner.bat" sign --key private.pk8 --cert certificate.pem --out hevy-privado.apk app-release-unsigned.apk
   ```

8. Instala el APK con `adb install -r <ruta>\hevy-privado.apk`.

## Pulsera

1. Copia la carpeta `wearable/` a `<copia-privada>\wearable`.
2. Sustituye el canal por la versión privada:

   ```powershell
   Copy-Item poc\notify-hevy\vela\channel.js <copia-privada>\wearable\src\common\channel.js -Force
   ```

3. En `<copia-privada>\wearable\src\manifest.json`, añade en `features`: `{ "name": "system.interconnect" }`,
   pon `"package": "com.xiaomi.xms.wearable.demo"` y sube `versionCode`.
4. Compila como indica [wearable/README.md](../../wearable/README.md), con el mismo par de firma del APK en `sign/debug/`.
5. Instala el RPK según el [ADR-0005](../../docs/adr/0005-instalacion-rpk.md).

## Comprobaciones

- `python tools/check_notify_demo.py <apk> <rpk> --build-tools <ruta>` valida la pareja (ver el [README del PoC](README.md)).
- En la pulsera, la página debe pasar de «Conectando…» a la serie o a «Sin entreno», y no decir «Sin canal». La pulsera no puede
  enviar nada (error 1006) hasta que recibe algo: por eso el móvil le manda un mensaje corto cada 5 s mientras calla.
- Actualizar Notify con la app en marcha no debe dejarla colgada: reinstala Notify encima con un entreno abierto. A veces Notify
  no arranca su Bluetooth después de actualizarse: si en 30 s no conecta, ábrela una vez. El proceso de la app debe ser el
  mismo. Si la app de la pulsera estaba abierta durante el corte, puede mostrar la serie y no poder completarla: sal y ábrela.
- Al empezar un entreno, la app de la pulsera se abre sola una vez. No enciende la pantalla. Si se quedó abierta del entreno
  anterior, puede seguir mostrando ese: pulsa «Salir» y ábrela.
- Al terminar solo un descanso, la pulsera recibe «Descanso terminado» y vibra. Si se omite el descanso, no. La primera vez
  Notify puede pedir permiso. El resultado queda en `adb logcat -s HevyRemote`.
- En Android puede hacer falta «Permitir ajustes restringidos» en la ficha de la app antes de dar el acceso a notificaciones.

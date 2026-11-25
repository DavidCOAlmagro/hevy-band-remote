# Pantalla de capturas de Hevy

Al abrir **Hevy Remote**, la pantalla muestra el estado del acceso a
notificaciones. **Abrir ajustes de notificaciones** lleva al ajuste del
sistema. El historial muestra la fecha, la hora local y el tipo de cada
evento, del más reciente al más antiguo. Se actualiza al volver a la
pantalla o al pulsar **Actualizar historial**.

**Exportar JSON** abre el selector de documentos de Android. Al elegir un
destino, la app escribe una instantánea del buffer en ese archivo como JSON
UTF-8. Revisa el archivo y retira datos personales antes de compartirlo,
según la [guía de instalación y pruebas](../../docs/setup/USER_SETUP.md#35-hacer-las-pruebas-y-enviar-resultados).

**Borrar todas las capturas** pide confirmación y vacía el historial de la
app. Las copias que ya se exportaron se eliminan desde donde se guardaron.
El listener y la pantalla usan el mismo buffer de hasta 32 eventos. El
historial se pierde cuando termina el proceso de la app.

## Verificación automatizada

Desde `android/`, ejecuta `./gradlew test assembleDebug`.
`CaptureExportTest` usa el mismo escritor que recibe el destino del
selector. Escribe un JSON sintético con un carácter acentuado en un archivo
temporal y compara el archivo byte a byte con el JSON original en UTF-8.
`NotificationCaptureTest` registra dos eventos sintéticos y comprueba que,
tras borrarlos, la instantánea es `[]`. También comprueba que el listener
sigue clasificando los cambios de una notificación activa.

Estas pruebas se ejecutan en JVM. La interacción con el selector del
sistema queda pendiente de verificación en Android.

[Selector de documentos de Android](https://developer.android.com/training/data-storage/shared/documents-files#create-file)

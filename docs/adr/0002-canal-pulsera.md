# ADR-0002: canal con la pulsera

Estado: **propuesta** (se decide en G2).

- **Decisión provisional:** quick app Vela + `system.interconnect` + SDK XMS oficial, a través de Mi Fitness sin modificar.
- **Alternativas, en orden:** B) `MediaSession` en el control de música; C) Gadgetbridge.
- **Rechazadas para producción:** root o LSPosed, Mi Fitness modificado, firmware especial, Bluetooth directo y el AAR de Notify.
- **Consecuencias:** todo pasa por la interfaz `BandLink`. Si la PoC 4a falla con la app global se pasa a B. **No** se cambia de Mi Fitness ni se desvincula la pulsera sin aprobación del usuario.

## Excepción de ensayo: Notify (#87)

Se autoriza únicamente una PoC aislada de `system.interconnect` con Notify como instalador y puente Android. No cambia la decisión provisional ni selecciona Notify para el producto; la selección final permanece pendiente de G2. La PoC usa textos y mensajes sintéticos y mantiene la #22 como ensayo del ejemplo y SDK oficiales de Xiaomi.

La guía de [Notify para desarrollo VelaJS](https://www.mibandnotify.com/xiaomi-mi-band/notify-xms-app-instructions.php) identifica su `xms-wearable-lib_1.4_release.aar` como una biblioteca personalizada para la conexión de Notify e indica que el AAR oficial de Xiaomi no la sustituye. Por tanto, el AAR de Notify es distinto del obtenido por la #23: debe adquirirse por separado para el ensayo, permanecer local y fuera de Git, no incluirse en artefactos distribuidos y no convertirse todavía en una dependencia del proyecto. Antes de cualquier incorporación futura hay que revisar y documentar su licencia, permisos Android, avisos y condiciones de redistribución. Esta revisión no da por satisfechos esos requisitos.

La #87 registra que la persona propietaria ya comprobó Hello World y la sonda en una Band 10 con Notify. Falta registrar como evidencia de aceptación que un mensaje sintético enviado desde el móvil aparece en la pulsera y otro enviado desde la pulsera llega al móvil; cada recepción debe observarse en el extremo receptor (un callback de envío no basta). También falta comprobar que la prueba no interfiere con los controles de Spotify usados durante el entrenamiento. Se anotan versión de Notify, resultado, errores y límites, sin publicar credenciales, identificadores del dispositivo ni volcados de notificaciones. Hasta registrar esos resultados, la comunicación bidireccional y la convivencia con Spotify siguen **no probadas**. La conexión, emparejamiento y permisos los maneja la persona propietaria.

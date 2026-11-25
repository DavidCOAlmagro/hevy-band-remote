# Captura de notificaciones de Hevy

La PoC registra en memoria las notificaciones cuyo paquete es exactamente
`com.hevy`. Los callbacks filtran el paquete antes de leer la notificación o sus
extras. La app declara el servicio protegido por
`BIND_NOTIFICATION_LISTENER_SERVICE`. Android solo conecta el servicio cuando
la persona propietaria habilita manualmente el acceso a notificaciones.

## Uso local

1. Compila la variante de depuración según el [README de Android](../README.md).
2. En una sesión de diagnóstico autorizada, la persona propietaria habilita el
   acceso al listener y reproduce la publicación, el cambio y la retirada de
   una notificación de Hevy.
3. Con el depurador conectado al proceso de la app, detente después de
   `capture.record(...)` dentro de uno de los callbacks de
   `HevyNotificationListenerService`. Evalúa `capture.snapshotJson()` para ver
   el array JSON en el depurador. Trata el contenido como datos privados.

El buffer conserva los últimos 32 eventos en la instancia del servicio. El
volcado queda fuera de los archivos, Logcat y las interfaces de la app.

## Formato y límites

- `event` vale `published`, `changed` o `removed`. `observedAt` es la hora UTC
  de observación en ISO 8601. Un segundo callback de publicación con una clave
  activa se registra como cambio. Una retirada libera la clave y la desconexión
  reinicia el seguimiento. El primer callback observado de una clave se trata
  como publicación. Las claves de Android quedan fuera del JSON.
- Cada evento lleva ID de canal, categoría, flags, plantilla, campos de
  cronómetro de Android y acciones disponibles. `chronometer.whenMillis` es el
  valor bruto de `Notification.when`. Los datos opcionales ausentes son
  `null`. Android puede entregar una notificación reducida en la retirada.
- Los extras incluyen el tipo de ejecución y, cuando es representable, el
  valor. Se admiten texto, booleanos, números finitos, caracteres, bundles,
  listas y arrays. Los estados `unsupported`, `unreadable` y `nonFinite`
  describen valores que no se vuelcan. Hay un límite de 256 nodos por evento,
  seis niveles de anidación y 1024 caracteres por texto o clave. Los extras
  recortados se marcan como `truncated`, y los títulos y plantilla se recortan
  a 1024 caracteres.
- Cada acción disponible incluye título, `isAuthenticationRequired` y
  `pendingIntentType`. El tipo es `activity`, `broadcast`,
  `foregroundService`, `service`, `unknown` cuando el SDK no lo identifica,
  o `null` si falta el `PendingIntent`. La PoC se limita a leer metadatos
  públicos. La revisión de la estructura real de Hevy queda pendiente de la
  captura en un dispositivo.

[API del listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService) · [Campos de notificación](https://developer.android.com/reference/android/app/Notification) · [Tipos de PendingIntent](https://developer.android.com/reference/android/app/PendingIntent)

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
  públicos.
- `remoteViews` contiene `contentView`, `bigContentView` y
  `headsUpContentView`. Cada variante ausente vale `null`. Las presentes se
  inflan en el hilo principal del listener con `RemoteViews.apply()` y se
  inspeccionan sin adjuntarlas a una ventana. El árbol empieza en `root` y
  conserva el orden de los hijos en `children`.
- Cada nodo recoge `class`, `idName` si se resuelve el nombre del recurso,
  `text` en vistas `TextView`, `contentDescription`, `visibility`, `clickable`
  e `isChronometer`. `visibility` representa el valor de la propia vista
  (`0` visible, `4` invisible, `8` oculta). Los textos y descripciones se
  limitan a 1024 caracteres. Cada árbol conserva hasta 128 nodos y 16 niveles
  contando la raíz. Si se omite parte del árbol, `truncated` vale `true`.
- Si falla la inflación de una variante o la lectura de un nodo, su
  `diagnostic` guarda un motivo (`inflationFailed` o `viewReadFailed`) y el
  tipo de excepción. Los mensajes, las causas y las trazas de las excepciones
  quedan fuera del JSON. Se sigue leyendo el resto de variantes y nodos
  accesibles.

La inflación de vistas reales de Hevy sigue siendo una hipótesis. Android puede
omitir las vistas en la notificación o impedir el acceso a recursos de otra app.
La captura registra propiedades sin pulsar vistas, ejecutar `PendingIntent` ni
inferir en qué fase está el entrenamiento.

## Pruebas

Desde `android/`, ejecuta `./gradlew test assembleDebug` según el
[README de Android](../README.md). Robolectric prueba la inflación con
`RemoteViews` sintéticos en la API 35 sin dispositivos ni cuentas.

[API del listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService) · [Campos de notificación](https://developer.android.com/reference/android/app/Notification) · [Tipos de PendingIntent](https://developer.android.com/reference/android/app/PendingIntent) · [RemoteViews.apply()](https://developer.android.com/reference/android/widget/RemoteViews#apply(android.content.Context,%20android.view.ViewGroup))

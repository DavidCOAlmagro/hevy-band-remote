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
3. Desde la [pantalla de capturas](../app/README.md), revisa el historial,
   exporta el JSON o borra todos los eventos guardados.

El listener y la pantalla comparten un buffer en memoria con los últimos
32 eventos. El JSON se escribe en un archivo cuando la persona elige un
destino de exportación.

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

La PoC 1 leyó las vistas de Hevy 3.2.8 en español. Android puede omitirlas
o impedir el acceso a recursos de otra app. La captura registra propiedades y
metadatos sin enviar acciones.

## Ejecución manual de la PoC 2

- Solo se reconoce una notificación vigente de `com.hevy` con el canal y la
  categoría de entrenamiento observados. La vista expandida debe ser legible,
  con datos visibles y coherentes con el conjunto exacto de acciones de esa
  fase. Cada acción debe tener su propio `PendingIntent` de broadcast creado
  por Hevy en el mismo perfil y sin autenticación. Se siguen las señales y los
  formatos del [mapa de la PoC 1](../../docs/research/HEVY_FIELD_MAP.md#acciones-para-la-poc-2).
- La confirmación caduca si cambian el ejercicio, la serie, sus valores o
  la fase, si el descanso vence o el contador salta, o si se pierde la continuidad de la
  notificación. Los ticks observados conservan la confirmación. Se descarta
  una publicación vigente cuyos callbacks aún estén pendientes, porque puede
  ocultar una transición. El mapa no ofrece un identificador de sesión con
  el que distinguir dos sesiones idénticas sin una transición observable.
- Justo antes del envío se vuelve a consultar la lista activa de Android.
  Solo se usa el `PendingIntent` devuelto por esa consulta. La consulta y
  el envío son operaciones separadas. Si el token se cancela en ese intervalo,
  la pantalla muestra el error sin reintento. Una confirmación se usa una
  vez y solo puede haber un envío pendiente. Tras enviar **Completar serie**
  u **Omitir descanso**, el contexto debe cambiar para ofrecerla de nuevo.
- Durante 3 s tras el envío se busca un cambio compatible en una
  publicación posterior de la misma notificación. Para ±15 s se exige
  un salto en la dirección esperada descontando los ticks normales. Un
  cambio compatible puede tener otra causa, como un toque en Hevy. El
  historial manual guarda hasta ocho resultados en memoria con acción,
  fecha y hora y, si hay un cambio compatible, el tiempo de observación.

## Móvil del protocolo v1

`HevyPhoneCoordinator` es el lado móvil del [protocolo](../../protocol/README.md). Lee la pantalla
del `ManualActionExecutor` y ejecuta, por él, las cuatro acciones de G1: completar serie, saltar
descanso y ±15 s. El estado (con peso, repeticiones y cuenta atrás) y la revisión los construye
`WorkoutTracker`, en `core`.

- Antes de aceptar un comando se pregunta al ejecutor (`canPrepare`), que relee la notificación:
  si la acción ya no está, la respuesta es `rejected` con `unavailable` y no se envía nada.
- Si Hevy muestra un aviso de entrenamiento que no se puede leer, el estado es `unknown_format`
  y se rechaza todo comando. Sin aviso, `none`.
- No hay reintentos: un envío fallido da `failed` y uno sin cambio observado en 3 s da `unconfirmed`.
- `confirmed` solo se envía cuando el ejecutor observa el cambio esperado en Hevy.
- Tras completar una serie u omitir un descanso, el ejecutor no repite la acción durante 10 s si Hevy retira su aviso y vuelve a
  mostrar lo mismo.

## Pruebas

Desde `android/`, ejecuta `./gradlew test assembleDebug` según el
[README de Android](../README.md). Robolectric prueba la inflación con
`RemoteViews` sintéticos en la API 35 sin dispositivos ni cuentas.
La PoC 2 usa los fixtures sintéticos del mapa, `PendingIntent` simulados
y un reloj de prueba para cubrir la consulta vigente, los contextos
inválidos, las dobles confirmaciones, la cancelación y el seguimiento
del resultado. El efecto en Hevy con el móvil bloqueado se verifica en
[#15](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/15).

`WorkoutParserCriteriaTest` ([#36](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/36))
comprueba el valor esperado de cada fixture y que 6000 entradas aleatorias
(árboles mutados y basura) nunca lanzan excepciones: un formato no reconocido
devuelve `null`, el estado seguro.

[API del listener](https://developer.android.com/reference/android/service/notification/NotificationListenerService) · [Campos de notificación](https://developer.android.com/reference/android/app/Notification) · [Tipos de PendingIntent](https://developer.android.com/reference/android/app/PendingIntent) · [RemoteViews.apply()](https://developer.android.com/reference/android/widget/RemoteViews#apply(android.content.Context,%20android.view.ViewGroup))

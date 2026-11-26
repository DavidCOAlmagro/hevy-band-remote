# ADR-0001: integrar Hevy por su notificación

Estado: **aceptada con límites en G1** (26 de noviembre de 2026).

## Decisión

Leer la notificación de entrenamiento de Hevy mediante `NotificationListenerService` y ejecutar únicamente los cuatro `PendingIntent` de tipo `broadcast` de la tabla. La vía funciona con el formato observado en Hevy 3.2.8 en español sobre Android 17. Se lee la notificación con `NotificationListenerService` y se ejecuta el `PendingIntent` que Hevy publica. La integración mantiene el diseño sin Pro, root, modificaciones de Hevy ni endpoints privados.

La PoC 1 identificó el aviso de entrenamiento de `com.hevy` y leyó ejercicio, serie, valores previstos y descanso en las `RemoteViews`. Usar solo texto visible hasta la raíz y distinguir la serie actual de la siguiente durante el descanso. El formato depende de la versión y del idioma. [Mapa de campos y acciones](../research/HEVY_FIELD_MAP.md) · [Análisis de la PoC 1](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/13).

| Acción permitida | Fase y título publicado por Hevy | Cambio que permite confirmar el resultado |
| --- | --- | --- |
| Completar la serie mostrada | Serie · `Completar serie` | Hevy avanza de serie o entra en descanso |
| Saltar el descanso | Descanso · `Omitir` | Hevy sale del descanso |
| Ampliar el descanso 15 s | Descanso · `+15s` | El contador refleja la ampliación, teniendo en cuenta el tiempo transcurrido |
| Reducir el descanso 15 s | Descanso · `-15s` | El contador refleja la reducción, teniendo en cuenta el tiempo transcurrido |

Antes de enviar, solicitar confirmación y volver a validar en el aviso vigente el ejercicio, la serie, la fase visible y las acciones esperadas. Usar el `PendingIntent` de la consulta activa, creado por Hevy en el mismo perfil y sin requisito de autenticación. En serie debe aparecer solo el broadcast de completar. En descanso deben aparecer los tres broadcasts de la tabla. Deshabilitar el control si el formato es desconocido o la acción resulta ausente, ambigua o de otro tipo. Si caduca la confirmación, descartar el envío. Tras un envío, indicar «hecho» solo al observar un cambio compatible en Hevy. El cambio también puede deberse a un toque en Hevy. Si falta evidencia, indicar «sin confirmar» y evitar reintentos automáticos. [Ejecutor de la PoC 2](https://github.com/DavidCOAlmagro/hevy-band-remote/pull/67).

## Alcance de la evidencia

Las cuatro acciones pasaron con el móvil desbloqueado y durante un bloqueo breve. Para este último ensayo se confirmó con el móvil desbloqueado y se bloqueó la pantalla durante la espera de 10 s previa al envío. El primer intento bloqueado de `+15s` se descartó antes del envío porque la confirmación dejó de ser válida. Se desconoce la causa concreta. La repetición con un descanso recién iniciado pasó. [Prueba física de la PoC 2](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/15).

Quedan pendientes la prueba tras 10 min de bloqueo, los 60 min de RF-010 y las series de repeticiones y mediciones de integración de RF-001 a RF-009. G1 acepta la vía Android para continuar las PoC. El canal con la pulsera corresponde a G2 y la autorización del MVP a G3. [Requisitos y criterios de aceptación](../requirements/REQUIREMENTS.md).

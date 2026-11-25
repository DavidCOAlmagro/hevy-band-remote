# ADR-0001: integrar Hevy por su notificación

Estado: **propuesta** (se acepta o rechaza en G1).

- **Decisión:** leer la notificación de entrenamiento con `NotificationListenerService` y actuar con los `PendingIntent` que Hevy publica.
- **Motivo:** sin Pro, sin root, sin modificar Hevy y sin endpoints privados.
- **Consecuencias:** dependemos de un formato no documentado. Se admite inflar `RemoteViews` si los datos no están en `extras`. AccessibilityService solo si G1 falla y con un ADR nuevo.

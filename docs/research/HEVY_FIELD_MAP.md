# Mapa de la notificación de entrenamiento

La PoC 1 leyó el ejercicio, la serie y los valores previstos en las vistas de Hevy 3.2.8 en español (Android 17). La cuenta atrás se puede leer mientras la sección de descanso esté visible. La PoC 2 dispone de cuatro acciones identificables para su prueba manual. [Prueba física](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/12) · [Requisitos y criterios](../requirements/REQUIREMENTS.md).

## Qué se observó

Las cuatro exportaciones privadas tenían 32, 32, 5 y 6 eventos. Hay 61 eventos distintos por igualdad del objeto JSON completo, incluidos los tiempos de observación. Los dos tramos largos comparten 9 y los dos cortos comparten 5. Las frecuencias siguientes cuentan cada evento una vez.

| Acciones de la notificación | Eventos | Vistas y texto |
| --- | ---: | --- |
| `Completar serie` | 3 | Un caso con kg y reps, otro por tiempo y otro con reps sin peso |
| `Omitir`, `-15s`, `+15s` | 50 | Descanso visible y datos de la siguiente serie con kg y reps |
| `Abrir aplicación` | 2 | Serie numerada con el literal `No hay valores` |
| `Añadir un ejercicio` | 1 | Texto de serie vacío y oculto |
| Sin acciones | 5 | Sin vistas. Incluye una publicación en el canal de entrenamiento y la retirada de un aviso del canal de temporizador |

En los 56 eventos con vistas se leyeron los mismos tres textos por ID en `bigContentView` y `contentView`, con diferencias en la visibilidad de sus antecesores. Ambos árboles se inflaron sin truncamiento. `headsUpContentView` estaba ausente. Los extras `android.title` y `android.text` eran nulos en esos eventos. [Resultados de peso, tiempo y peso corporal](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/12#issuecomment-7178226536).

## Campos y fiabilidad

La fuente preferida es `remoteViews.bigContentView.root`, recorrida por `children`. Los IDs de texto tienen el prefijo `ongoing_notification_expanded_` y los sufijos de la tabla. En `contentView` el prefijo cambia a `ongoing_notification_collapsed_`. Solo se usa un valor visible en todo el camino hasta la raíz (`visibility == 0`). En descanso la sección estática compacta estaba oculta, aunque sus textos tuvieran visibilidad propia 0.

| Campo | Origen y significado | Fiabilidad y límites |
| --- | --- | --- |
| Entrenamiento activo (RF-001) | El listener filtra `com.hevy`; `channelId == FOREGROUND_SERVICE_NOTIFICATION_CHANNEL_ID` y `category == workout` identifican el aviso de entrenamiento observado. Puede publicarse antes de tener vistas. | La única retirada registrada corresponde a `timer_alarm_channel_id`. Su retirada no termina la sesión. Falta observar el ciclo completo del aviso de entrenamiento y medir los plazos. |
| Ejercicio (RF-002) | `exercise_title.text` dentro de una vista de serie o descanso reconocida. En el segundo tramo aparecieron dos títulos de ejercicio. | Es texto libre. Con `Añadir un ejercicio` el mismo nodo contiene un encabezado de interfaz. Tratar ese estado como vacío. |
| Serie (RF-003) | `set_info_text.text` contiene `Serie i/n - …` en serie. En descanso, `Siguiente: Serie i de n (…)` identifica explícitamente la próxima. | Los índices se refieren al ejercicio mostrado. Conservar el significado de «siguiente» al presentar los datos de descanso. |
| Peso, reps y duración prevista (RF-004) | Sufijos vistos en serie: `P kg x R reps`, `MM:SS`, `R reps` y `No hay valores`. El ejemplo de descanso contenía `P kg x R reps`. | Mostrar «—» para un dato ausente. Una duración identifica una serie por tiempo y las reps sin peso se conservan como tales. Libras, decimales, otros idiomas y descansos de otras modalidades quedan sin validar. |
| Descanso restante (RF-005) | `rest_timer_text.text` contiene `Descanso M:SS` bajo `timer_section` visible en fase de descanso. | En una serie con peso quedaba texto de descanso en el hijo visible de una sección oculta (`visibility == 8`). En los eventos con vistas `chronometer.showChronometer` era falso. Faltan la comparación con reloj de referencia y la medición en la pulsera. |
| Cambio (RF-007) | Los callbacks `changed` traen las vistas y acciones actuales. Se observaron dos ejercicios en un tramo y una secuencia de 29 publicaciones de descanso a intervalos aproximados de un segundo. | Un cambio puede ser solo el contador. La cadencia del móvil no mide la latencia de la pulsera. |
| Editar peso/reps (RF-016) | Ninguna acción capturada ofrece edición. `Abrir aplicación` abre la interfaz de Hevy según su título. | Inviable por la notificación observada. La documentación de Hevy sitúa la edición en la app. [Fuente](FINDINGS.md#1-hevy-en-android). |
| Ejercicios restantes (RF-017) | El texto «Siguiente» da una serie. En las vistas no aparece un total de ejercicios pendientes ni una lista del resto de la sesión. | Inviable por esta vía y versión. Un cambio de título no permite reconstruir el plan. |
| Progreso general (RF-018) | Los índices pertenecen a la serie y la barra observada pertenece al descanso. En los 56 eventos con vistas, `android.progress` y `android.progressMax` eran cero. | Inviable por esta vía y versión. No hay numerador ni denominador de todo el entrenamiento. |

## Acciones para la PoC 2

En la muestra, cada una de estas acciones de `actions[]` tenía `pendingIntentType == broadcast` e `isAuthenticationRequired == false`. La tabla asocia el significado al título exacto en español y a la fase. La posición cero cambia de función. El número de acciones tampoco identifica una serie por sí solo.

| RF | Fase y señales coherentes | Título observado | Acción que se puede presentar para confirmación |
| --- | --- | --- | --- |
| RF-006 | Serie visible y acción única de completar | `Completar serie` | Completar la serie mostrada |
| RF-008 | Descanso visible y las tres acciones de descanso | `Omitir` | Saltar ese descanso |
| RF-009 | Igual que RF-008 | `-15s` | Reducir el descanso 15 s |
| RF-009 | Igual que RF-008 | `+15s` | Ampliar el descanso 15 s |

Volver a comprobar la notificación vigente y su fase al confirmar. Una acción ausente, ambigua o de otro tipo, una vista ilegible, una sección oculta necesaria o un formato desconocido dejan el control deshabilitado. `Abrir aplicación` y `Añadir un ejercicio` eran de tipo `activity` y quedan fuera de estos cuatro controles. El idioma y la versión limitan el reconocimiento. La PoC 1 no envió ningún `PendingIntent`. El efecto real y la ejecución con el teléfono bloqueado se prueban en la [PoC 2](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/15).

Los [fixtures sintéticos](../../android/hevy-source/src/test/resources/poc1/README.md) conservan solo la estructura necesaria para reproducir estas decisiones.

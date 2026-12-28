# Integración real por Notify (PoC 5)

Prepara la [#34](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/34), la
prueba física de la [#33](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/33):
un dato real de Hevy en la pulsera y una acción real con confirmación. El canal sigue
limitado por el [ADR-0002](../../docs/adr/0002-canal-pulsera.md) a ensayos privados.
**Antes de la #34 falta la decisión posterior que autorice acciones reales de Hevy por
este puente** (con un entrenamiento de prueba desechable). Hasta entonces las pruebas
automáticas usan solo lecturas falsas.

Para compilar la versión privada del móvil y la pulsera, ver [COMPILAR.md](COMPILAR.md).

## Qué hay

| Pieza | Dónde | Se compila en CI |
| --- | --- | --- |
| Coordinador del móvil con datos reales de Hevy | `android/hevy-source/.../HevyPhoneCoordinator.kt` | Sí |
| Pantalla de la Band con conexión real | `wearable/src/common/workout-live.js` | Sí (pruebas Node) |
| Pegamento con la biblioteca de Notify | `android/NotifyBridge.kt` | No: necesita el AAR |
| Adaptador `BandLink` sobre Notify (el que usa la app con `BandChannel`) | `android/NotifyBandLink.kt`, `RestEnd.kt`, `WearableTransport.kt`, `WorkoutStart.kt`, `PrivateHevyApplication.kt` | No: necesita el AAR. Su prueba (`android/test/`) usa un transporte falso |
| Página Vela que usa Interconnect | `vela/live.ux` | No: necesita `@system.interconnect` |
| Canal de la pantalla de entrenamiento (MVP) | `vela/channel.js` | No: sustituye a `wearable/src/common/channel.js` y necesita `@system.interconnect` |

El coordinador usa `ManualActionExecutor`: confirma la serie vigente, rechaza una
pantalla vieja, envía una sola vez y observa el cambio en la notificación de Hevy. El
ACK final `confirmed` solo sale cuando se ve la serie siguiente; que el mensaje llegue
no cuenta. Anuncia ejercicio y serie; en descanso no anuncia acciones ni cuenta atrás.

## Preparación local (fuera de Git)

- Android: parte de la copia privada de la demo de Notify. Copia los módulos `core` y
  `hevy-source` (JDK 17), añade `NotifyBridge.kt` y declara en su manifiesto el
  `HevyNotificationListenerService`, como en `android/app/src/main/AndroidManifest.xml`.
  Llama a `NotifyBridge(context, estado).connect()` desde la pantalla de la demo. La app
  no debe pedir `INTERNET`.
- Vela: copia `wearable/src/common/` a la copia privada, usa `vela/live.ux` como página
  de entrada y añade `system.interconnect` al manifiesto. Conserva el paquete y la firma
  de las pruebas anteriores.
- Verifica la pareja con `python tools/check_notify_demo.py <apk> <rpk> --build-tools <ruta>`.
- Los tiempos quedan en `NotifyBridge.timings` (en memoria). No subas capturas, nombres
  de ejercicios reales ni identificadores.

## Prueba física de la #34 (la hace la persona propietaria)

Solo con un entrenamiento desechable de Hevy, con 3 series o más del mismo ejercicio.

1. Concede el acceso a notificaciones, empieza el entrenamiento y abre la página en la
   Band. Comprueba que muestra el ejercicio y **Serie 1 de N** reales.
2. Pulsa **Completar**, luego **Confirmar**. Debe completarse **exactamente una** serie
   y la Band mostrará **Serie confirmada**. Repite con el móvil bloqueado y desbloqueado.
3. Abre **Completar** y, antes de confirmar, cambia de serie en Hevy. Al pulsar
   **Confirmar** no debe completarse nada.
4. Anota los tiempos de `NotifyBridge.timings` y el resultado en un comentario de la #34
   sin datos personales.

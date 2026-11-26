# Informe de viabilidad

## G0 aprobada el 26 de noviembre de 2026

**Seguir con las pruebas de concepto del plan A.** Se conocen las versiones del equipo y el propietario ha elegido el instalador. Las pruebas existentes cubren las incógnitas en el orden previsto. G1 decidirá qué puede leer y accionar la app, G2 decidirá el canal y G3 seguirá siendo la condición para iniciar el MVP integrado.

- La unidad es una Smart Band 10 M2459B1 sin NFC, con SO 3.2.7. El móvil tiene Android 17 (SDK 37), Hevy 3.2.8 en el perfil personal con cuenta gratuita y Mi Fitness global 3.60.0i. El mercado exacto queda por confirmar. [Inventario y confirmaciones de #1](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/1).
- El propietario vio los datos de serie y descanso en la pantalla de bloqueo y pudo completar una serie y omitir el descanso a mano. El inspector leyó los campos de serie y descanso en #12. La ejecución desde otra app se prueba en #15. [Mapa de la PoC 1](HEVY_FIELD_MAP.md). [Observaciones de #2](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/2).
- El reproductor habitual muestra el artista en la Band y responde a sus botones con el móvil bloqueado. Quedan por medir el retraso y el recorte de títulos. Una `MediaSession` propia requiere #28 si se activa el plan B. [Prueba de #3](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/3).
- El propietario eligió AstroBox para instalar durante las pruebas físicas. La ejecución de un RPK en esta unidad corresponde a #21. La presencia del servicio XMS en Mi Fitness global permite intentar #22, donde se comprobará si autoriza y comunica con el ejemplo oficial. [Decisión de #4](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/4) y [lecturas del dispositivo](FINDINGS.md#35-datos-de-los-dispositivos-del-proyecto-2026-11-25).

| Componente | Viabilidad | Por qué | Qué lo confirma |
| --- | --- | --- | --- |
| Detectar el entrenamiento | **Muy probable** | Notificación, canal y categoría vistos en el móvil (FINDINGS §3.5) | PoC 1 |
| Leer ejercicio, serie, peso y reps | **Lectura observada** | Vistas propias en tres modalidades. [Mapa](HEVY_FIELD_MAP.md) | Medir criterios por RF |
| Completar serie, omitir y ±15 s | **Muy probable** | Acciones de tipo broadcast observadas. El envío desde nuestra app queda por probar | PoC 2 |
| Leer el descanso restante | **Lectura observada** | Texto del contador con la sección de descanso visible | Sonda y medición en la pulsera |
| Accionar con el móvil bloqueado | **Incierta** | Completar y omitir funcionan al pulsar a mano. Falta comprobar el envío desde otra app | PoC 2 |
| Ejecutar una app propia en la Band 10 | **Muy probable** | Varios proyectos; sin vía oficial de instalación | PoC 3 |
| Comunicación con Mi Fitness chino | **Muy probable** | Probado por terceros en Band 10 | PoC 4a y 4 |
| Comunicación con Mi Fitness global | **Incierta, con buena señal** | Servicio registrado, exportado y sin permiso declarado. La autorización y la comunicación se probarán en #22 | PoC 4a |
| Cuenta atrás con la app de la pulsera abierta | **Probable** | Timers Vela en primer plano | Sonda de capacidades |
| Cuenta atrás con la app cerrada o pantalla apagada | **Dudosa** | Vela detiene las apps en segundo plano | Sonda de capacidades |
| Vibrar al acabar el descanso | **Muy probable** | `vibrate`, `NotifyApi` o la propia notificación de Hevy reenviada | M6 |
| Cambiar peso y repeticiones | **Inviable en la vía observada** | La PoC 1 no encontró acciones de edición en la notificación de Hevy 3.2.8 | [Mapa](HEVY_FIELD_MAP.md) |

## Planes de comunicación

- **A (provisional):** quick app Vela + SDK oficial + Mi Fitness sin modificar. La mejor experiencia.
- **B (si falla A):** nuestra app publica una `MediaSession` y la pulsera la ve en su control de música. Sin RPK, sin AstroBox y sin dar la cuenta a terceros. Título = ejercicio y serie; artista = peso × reps; botones = completar o saltar. Pega: compite con la música real y confirma peor.
- **C (si fallan A y B):** Gadgetbridge. Implica dejar Mi Fitness y, hoy, aportar el sentido pulsera→móvil.
- **Descartados:** root, LSPosed, Mi Fitness modificado, cambio de firmware y Bluetooth directo (compite con Mi Fitness).

## Riesgos y bloqueos por prioridad

| # | Riesgo | Impacto | Mitigación |
| --- | --- | --- | --- |
| 1 | El Mi Fitness global rechaza apps de terceros | Cae el plan A | PoC 4a con el ejemplo oficial antes de programar; plan B |
| 2 | Hevy oculta los datos o exige desbloquear | Caen RF-006, 008 y 010 | PoC 1 y 2 al principio; inflar `RemoteViews` |
| 3 | Instalar el RPK exige dar credenciales o clave a un tercero y re-emparejar | Seguridad y molestia | Decisión explícita del usuario; el plan B no lo necesita |
| 4 | La app de la pulsera se detiene en segundo plano | Hay que reabrirla | Sonda; `launchWearApp`; `setKeepScreenOn` si funciona |
| 5 | Doble pulsación o estado viejo completa otra serie | Datos erróneos en Hevy | Protocolo con `rev`, `sid`, id único y sin reintentos |
| 6 | Hevy cambia la notificación | Se rompe la lectura | Modo seguro "formato desconocido"; ejemplos por versión |
| 7 | Android cierra la app o Mi Fitness | Desconexiones | Sin restricción de batería; volver a registrar listeners |
| 8 | SDK propietario y marcas de Hevy y Xiaomi | Limita publicar | Descarga con hash; revisión antes de hacerlo público |

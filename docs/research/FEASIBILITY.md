# Informe de viabilidad

Resumen de [FINDINGS.md](FINDINGS.md). En los dispositivos del proyecto solo se ha leído información (§3.5): no se ha instalado ni ejecutado nada.

| Componente | Viabilidad | Por qué | Qué lo confirma |
| --- | --- | --- | --- |
| Detectar el entrenamiento | **Muy probable** | Notificación, canal y categoría vistos en el móvil (FINDINGS §3.5) | PoC 1 |
| Leer ejercicio, serie, peso y reps | **Incierta** | Título y texto vacíos: hay que sacarlos de `RemoteViews` | PoC 1 |
| Completar serie, omitir y ±15 s | **Muy probable** | Acciones estándar de tipo broadcast vistas en el móvil; sin ejecutar | PoC 2 |
| Leer el descanso restante | **Incierta** | Sin cronómetro estándar: solo podría salir de `RemoteViews` | PoC 1 |
| Accionar con el móvil bloqueado | **Incierta** | Depende de `isAuthenticationRequired` y de Hevy | PoC 2 |
| Ejecutar una app propia en la Band 10 | **Muy probable** | Varios proyectos; sin vía oficial de instalación | PoC 3 |
| Comunicación con Mi Fitness chino | **Muy probable** | Probado por terceros en Band 10 | PoC 4a y 4 |
| Comunicación con Mi Fitness global | **Incierta, con buena señal** | El servicio existe y es accesible en el móvil del proyecto (FINDINGS §3.5); falta ver si autoriza | PoC 4a |
| Cuenta atrás con la app de la pulsera abierta | **Probable** | Timers Vela en primer plano | Sonda de capacidades |
| Cuenta atrás con la app cerrada o pantalla apagada | **Dudosa** | Vela detiene las apps en segundo plano | Sonda de capacidades |
| Vibrar al acabar el descanso | **Muy probable** | `vibrate`, `NotifyApi` o la propia notificación de Hevy reenviada | M6 |
| Cambiar peso y repeticiones | **Bloqueada** | Hevy dice que se editan en la app | Solo si la PoC 1 encuentra una entrada |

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

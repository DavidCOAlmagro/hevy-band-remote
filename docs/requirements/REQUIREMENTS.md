# Requisitos

Estados: **Confirmado** (probado en nuestros dispositivos), **Pendiente** (viable sobre el papel), **Bloqueado** (sin mecanismo conocido), **Inviable**.
En [G0](../research/FEASIBILITY.md) se observaron la notificación de Hevy y el reproductor habitual en el equipo del proyecto. En [G1](../adr/0001-integracion-hevy.md) se aceptó con límites la vía de la notificación. La [PoC 2 física](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/15) comprobó las cuatro acciones desde Android. Los criterios completos de integración siguen pendientes. Las cifras son objetivos que se revisan en G1 y G2.

## Funcionales

| ID | Requisito | Estado | Dependencia y evidencia | Criterio de aceptación |
| --- | --- | --- | --- | --- |
| RF-001 | Detectar entrenamiento activo | Pendiente | PoC 1. Señal observada. Falta medir inicio y retirada del aviso de entrenamiento | ≤ 3 s al empezar y ≤ 5 s al acabar, 5 de 5 veces |
| RF-002 | Ejercicio actual | Pendiente | PoC 1. Dos títulos en el segundo tramo. Falta la serie de 10 cambios | Coincide con Hevy en 10 de 10 cambios |
| RF-003 | Serie actual | Pendiente | PoC 1. Índices de serie actual y siguiente legibles. Falta la serie de 10 cambios | Coincide en 10 de 10 cambios |
| RF-004 | Peso y reps previstos | Pendiente | PoC 1. Peso × reps, solo reps y duración legibles. Falta verificar la presentación y «—» | Coincide, o muestra "—" si Hevy no lo da |
| RF-005 | Descanso restante | Pendiente | PoC 1, sonda. Cuenta atrás legible en la sección visible. Falta medir el error en la pulsera | Error ≤ 2 s con la app de la pulsera abierta |
| RF-006 | Completar serie | Pendiente | PoC 2. Completar pasó desbloqueado y con bloqueo breve. Pendientes las 20 pulsaciones desde la pulsera | 20 de 20 pulsaciones válidas completan exactamente una serie |
| RF-007 | Actualizar al cambiar | Pendiente | PoC 1, 4. Cambios en ejercicio, fase y contador. Falta medir latencia con conexión | ≤ 2 s en el 95 % con conexión |
| RF-008 | Saltar descanso | Pendiente | PoC 2. Omitir pasó desbloqueado y con bloqueo breve. Pendientes las 10 pulsaciones desde la pulsera | 10 de 10 |
| RF-009 | Más o menos descanso | Pendiente | PoC 2. Ambos ajustes pasaron desbloqueado y con bloqueo breve. El primer +15 s bloqueado se descartó antes del envío y la repetición pasó. Pendiente la serie de 10 desde la pulsera | 10 de 10 en los pasos de Hevy; si no existe, sin botón |
| RF-010 | Móvil bloqueado | Pendiente | PoC 2. Envío tras confirmar y bloquear durante una espera de 10 s. La tanda Notify se ejecutó tras desbloquear a los 10 min. Falta verificar la sesión de 60 min durante el bloqueo. [Ensayo](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/27) | RF-002 a RF-008 durante 60 min bloqueado |
| RF-011 | Estado de conexión | Pendiente | La PoC midió la recuperación del intercambio. Falta cronometrar la indicación de desconexión. [Ensayo](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/27) | Refleja la desconexión en ≤ 35 s con la app abierta |
| RF-012 | Reconectar solo | Pendiente | PoC Notify, 5/5 recuperaciones Bluetooth automáticas, máximo observado ≈30 s. Pendiente de verificar en la integración final. [Ensayo](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/27) | ≤ 30 s tras recuperar Bluetooth, 5 de 5 |
| RF-013 | Evitar doble serie | Pendiente | Protocolo | 0 dobles en 50 dobles toques y 50 duplicados simulados |
| RF-014 | Confirmación | Pendiente | Protocolo | "Hecho" solo si Hevy cambió; si no, "sin confirmar" |
| RF-015 | Vibrar al acabar descanso | Pendiente | Sonda | Vibra ≤ 3 s después del fin |
| RF-016 | Editar peso y reps | Inviable | PoC 1. Ninguna acción de edición en la notificación observada | Hevy indica que se hace en la app |
| RF-017 | Ejercicios restantes | Inviable | PoC 1. La siguiente serie es visible. Falta el total de ejercicios restantes | Solo está documentado el siguiente |
| RF-018 | Progreso general | Inviable | PoC 1. Solo hay progreso local de serie o descanso | Solo está documentada la duración |
| RF-019 | Personalizar interfaz | Pendiente | MVP | Al menos tamaño de texto y color |
| RF-020 | Otros Xiaomi | Pendiente | MVP | Otro modelo Vela probado |
| RF-021 | Español e inglés | Pendiente | MVP | Ningún texto visible fijo en el código |

Para RF-016 a RF-018, «Inviable» se limita a la vía permitida de la notificación observada en Hevy 3.2.8. El [mapa de campos y acciones](../research/HEVY_FIELD_MAP.md) documenta la evidencia de la PoC 1 y los límites de cada lectura.

## No funcionales

| ID | Criterio medible |
| --- | --- |
| RNF-001 | Todo funciona con cuenta gratuita de Hevy y herramientas gratuitas |
| RNF-002 | El manifest no declara `INTERNET` (lo comprueba CI) |
| RNF-003 | ≤ 3 puntos extra de batería del móvil y ≤ 5 de la pulsera por hora de entrenamiento |
| RNF-004 | Pulsación → orden enviada a Hevy: mediana ≤ 1,5 s y p95 ≤ 4 s |
| RNF-005 | Legible en 212×520; botones ≥ 60 px de alto; nada cortado por la cápsula |
| RNF-006 | `core` compila sin Android; el canal se cambia sin tocar `core` |
| RNF-007 | No se guarda historial; los volcados de la PoC se borran con un botón |
| RNF-008 | Cada fallo del protocolo tiene mensaje visible; ningún cierre inesperado en 60 min |
| RNF-009 | Cada módulo tiene un README de una página como máximo |
| RNF-010 | ≥ 80 % de líneas en `core`; ejemplos del protocolo validados en CI |
| RNF-011 | Prueba final hecha con una cuenta sin Pro |
| RNF-012 | No existe campo de usuario ni contraseña de Hevy |
| RNF-013 | Test: una notificación ajena se descarta antes de leer sus extras |
| RNF-014 | Test: todo comando con `sid` o `rev` antiguos se rechaza |

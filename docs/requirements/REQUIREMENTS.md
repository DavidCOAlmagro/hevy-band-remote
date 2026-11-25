# Requisitos

Estados: **Confirmado** (probado en nuestros dispositivos), **Pendiente** (viable sobre el papel), **Bloqueado** (sin mecanismo conocido), **Inviable**.
En [G0](../research/FEASIBILITY.md) se observaron la notificación de Hevy y el reproductor habitual en el equipo del proyecto. Los criterios de aceptación de la integración siguen pendientes de sus PoC. Las cifras son objetivos que se revisan en G1 y G2.

## Funcionales

| ID | Requisito | Estado | Depende de | Criterio de aceptación |
| --- | --- | --- | --- | --- |
| RF-001 | Detectar entrenamiento activo | Pendiente | PoC 1 | ≤ 3 s al empezar y ≤ 5 s al acabar, 5 de 5 veces |
| RF-002 | Ejercicio actual | Pendiente | PoC 1 | Coincide con Hevy en 10 de 10 cambios |
| RF-003 | Serie actual | Pendiente | PoC 1 | Coincide en 10 de 10 cambios |
| RF-004 | Peso y reps previstos | Pendiente | PoC 1 | Coincide, o muestra "—" si Hevy no lo da |
| RF-005 | Descanso restante | Pendiente | PoC 1, sonda | Error ≤ 2 s con la app de la pulsera abierta |
| RF-006 | Completar serie | Pendiente | PoC 2, 4 | 20 de 20 pulsaciones válidas completan exactamente una serie |
| RF-007 | Actualizar al cambiar | Pendiente | PoC 1, 4 | ≤ 2 s en el 95 % con conexión |
| RF-008 | Saltar descanso | Pendiente | PoC 2, 4 | 10 de 10 |
| RF-009 | Más o menos descanso | Pendiente | PoC 2, 4 | 10 de 10 en los pasos de Hevy; si no existe, sin botón |
| RF-010 | Móvil bloqueado | Pendiente | PoC 2, 4 | RF-002 a RF-008 durante 60 min bloqueado |
| RF-011 | Estado de conexión | Pendiente | PoC 4 | Refleja la desconexión en ≤ 35 s con la app abierta |
| RF-012 | Reconectar solo | Pendiente | PoC 4 | ≤ 30 s tras recuperar Bluetooth, 5 de 5 |
| RF-013 | Evitar doble serie | Pendiente | Protocolo | 0 dobles en 50 dobles toques y 50 duplicados simulados |
| RF-014 | Confirmación | Pendiente | Protocolo | "Hecho" solo si Hevy cambió; si no, "sin confirmar" |
| RF-015 | Vibrar al acabar descanso | Pendiente | Sonda | Vibra ≤ 3 s después del fin |
| RF-016 | Editar peso y reps | Bloqueado | — | Hevy indica que se hace en la app |
| RF-017 | Ejercicios restantes | Bloqueado | PoC 1 | Solo está documentado el siguiente |
| RF-018 | Progreso general | Bloqueado | PoC 1 | Solo está documentada la duración |
| RF-019 | Personalizar interfaz | Pendiente | MVP | Al menos tamaño de texto y color |
| RF-020 | Otros Xiaomi | Pendiente | MVP | Otro modelo Vela probado |
| RF-021 | Español e inglés | Pendiente | MVP | Ningún texto visible fijo en el código |

Ninguno se declara inviable todavía: RF-016 a RF-018 pasarán a serlo si la PoC 1 confirma que Hevy no expone esos datos.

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

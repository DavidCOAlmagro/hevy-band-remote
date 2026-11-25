# Normas para agentes

GitHub es la fuente de verdad: cada issue contiene lo necesario para resolverla. Responde en español; el código va en inglés.

## Antes de empezar

1. Lee la issue entera y sus dependencias. Si una dependencia sigue abierta, **para y dilo**.
2. Lee solo los documentos que cita. No explores todo el repositorio.
3. Rama `agente/<n>-<tema>` desde `main`, o un worktree si hay más agentes.

## Mientras trabajas

- Toca solo los archivos del alcance. Si necesitas otro módulo, coméntalo en la issue y espera.
- Respeta los [ADR](docs/adr/README.md) y el [protocolo](protocol/README.md). Solo el arquitecto los cambia.
- No inventes APIs, clases, campos de notificación ni capacidades de la pulsera. Cita documentación o una captura real; si no existe, déjalo como hipótesis.
- Sin dependencias nuevas sin justificarlas en la PR. No copies código GPL/AGPL o sin licencia.
- Escribe pruebas de lo que implementes. Usa simulaciones de `HevySource` y `BandLink`.
- No delegues en otros agentes. Si tras dos intentos sigues bloqueado, para y explica qué falta (así se decide si subir de modelo).
- Presupuesto orientativo: `agent:cheap` 30 turnos, `agent:medium` 60, `agent:architect` sin tope fijo.

## Prohibido

- Commits directos a `main`, fusionar PR o cerrar issues con pruebas físicas pendientes.
- Subir claves, credenciales, AAR, APK, RPK, logs, volcados de notificaciones o identificadores de dispositivos.
- Pedir `INTERNET`, usar root, modificar Hevy o Mi Fitness, o llamar a endpoints de Hevy.
- Tocar el móvil o la pulsera, aceptar emparejamientos o permisos, o manejar cuentas. Lo hace la persona en issues `human-required`.
- Acciones destructivas sin autorización.

## Antes de entregar

Ejecuta lo que aplique y pega la salida real:

- `python tools/check_repo.py`
- `python tools/check_protocol.py` (necesita el paquete `jsonschema`)
- las pruebas del módulo indicadas en su README

Abre una PR con `Refs #n` (usa `Closes #n` solo si no queda prueba física). Entrega: resumen, archivos, pruebas y resultado, limitaciones, trabajo pendiente e issue. Las PR con `security`, de protocolo o que ejecuten acciones sobre Hevy necesitan revisión antes de fusionar. La persona propietaria fusiona.

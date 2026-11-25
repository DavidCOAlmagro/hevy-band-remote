# Protocolo v1 (borrador, ADR-0004)

JSON en UTF-8, máximo 1 KB por mensaje. Esquema: [message.schema.json](schema/message.schema.json). Ejemplos: carpeta [examples](examples).
Se congela cuando pase la PoC 4a. Hasta entonces solo lo cambia el arquitecto.

| Campo | Significado |
| --- | --- |
| `v` | Versión mayor. Si no coincide, se responde `error` con motivo `version` |
| `t` | Tipo: `hello`, `welcome`, `get_state`, `state`, `cmd`, `ack`, `ping`, `pong`, `error` |
| `id` | Identificador único del emisor en la sesión (`w-17`, `p-203`) |
| `sid` | Sesión que crea el móvil en `welcome`. Cambia en cada reconexión |
| `ref` | `id` del mensaje al que se responde |

**Móvil → pulsera:** `welcome`, `state` (instantánea completa con `rev`), `ack`, `pong`, `error`.
**Pulsera → móvil:** `hello`, `get_state`, `cmd`, `ping`.

## Reglas

1. `rev` sube cuando cambian ejercicio, serie, fase o acciones disponibles. No sube por el paso de los segundos.
2. Un `cmd` lleva el `sid` y el `rev` mostrados en pantalla. Si alguno no es el actual: `ack rejected` (`stale`) y un `state` nuevo.
3. El móvil recuerda los últimos 64 `id` de la sesión. Un duplicado recibe el último `ack` de ese comando, **sin ejecutarlo otra vez**.
4. Solo hay un comando en vuelo. Otro distinto recibe `rejected` (`busy`). La pulsera ignora toques durante 1,5 s.
5. `ack`: `accepted` y después `confirmed` (Hevy cambió como se esperaba en 3 s) o `unconfirmed`. Otros finales: `rejected` y `failed`.
6. Ante `unconfirmed`, `failed` o 5 s sin respuesta, la pulsera avisa y envía `get_state`. **Nunca reenvía `complete_set`**.
7. Descanso: `remainingMs` en el momento del envío. La pulsera cuenta en local y se corrige con cada `state`. No se comparan relojes.
8. `ping` cada 15 s solo con la pantalla visible. Dos seguidos sin respuesta significan "desconectado".
9. Los campos desconocidos se ignoran. Las acciones que no estén en `actions` ni se muestran ni se aceptan.

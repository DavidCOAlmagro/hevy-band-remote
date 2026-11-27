# Protocolo v1

La revisión y fusión de [ADR-0004](../docs/adr/0004-protocolo.md) en #26 congela el contrato. El [esquema](schema/message.schema.json) define la estructura y los [ejemplos](examples) ilustran los mensajes.

Cada mensaje admite **hasta 1024 bytes inclusive** en ambos sentidos. Se cuentan los bytes UTF-8 del JSON tal como se transmite, incluidos espacios, escapes y campos desconocidos. Con Notify, se mide el JSON interior antes de envolverlo al enviar o después de extraerlo al recibir. La envoltura del transporte queda fuera del cómputo. El emisor debe comprobar el tamaño antes de enviar y el receptor debe descartar un mensaje superior al límite antes de procesarlo.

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

## Campos de una instantánea

El [mapa de Hevy 3.2.8 en español](../docs/research/HEVY_FIELD_MAP.md) identifica los valores visibles de la notificación. En cada instantánea se omiten o se envían como `null` los datos opcionales ausentes. Un valor de la instantánea anterior caduca al recibir la nueva. Durante un descanso, los valores previstos de peso, repeticiones o duración se refieren a la siguiente serie cuando Hevy los muestra.

| Campo | Significado |
| --- | --- |
| `exercise`, `set`, `sets` | Ejercicio e índices de la serie actual en fase `set`. En fase `rest` describen la **siguiente** serie anunciada. |
| `weight`, `reps` | Peso con unidad y repeticiones previstos, si se muestran. Una serie con solo repeticiones conserva `reps`. Si Hevy indica «No hay valores», se omiten o se envían como `null` los campos previstos de peso, repeticiones y duración. |
| `durationMs` | Duración prevista del esfuerzo en una serie por tiempo. Se convierte el texto visible `MM:SS` a milisegundos. Campo opcional desde v1. |
| `rest.remainingMs`, `rest.totalMs` | Cuenta atrás de la sección de descanso visible. El mapa acredita el tiempo restante. Si se desconoce el total, se omite `totalMs` o se envía como `null`. |
| `actions` | Solo se anuncian acciones reconocidas y disponibles en la notificación vigente. En `set` cabe `complete_set`; en `rest`, `skip_rest`, `rest_plus` o `rest_minus`. En `none`, `unknown_format` o ante acciones ambiguas se envía `[]`. |

## Verificación

Desde la raíz, `python tools/check_protocol.py` valida los ejemplos y `python -m unittest discover -s protocol/tests` comprueba la frontera de tamaño con texto multibyte.

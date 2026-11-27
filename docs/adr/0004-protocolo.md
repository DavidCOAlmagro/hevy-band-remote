# ADR-0004: estado completo y confirmación en dos pasos

Estado: **aceptada** al fusionar la PR de #26 tras revisión.

- **Decisión:** JSON v1 con instantáneas completas y `rev`; comandos con `id`, `sid` y `rev`; `ack` aceptado y después confirmado por Hevy. Completar una serie nunca se reintenta solo.
- **Motivo:** un mensaje perdido se arregla con la siguiente instantánea, y uno duplicado o viejo no puede completar otra serie (RF-013 y RNF-014).
- **Contrato:** [protocolo](../../protocol/README.md).

## Límite de v1 y evidencia física

Se fija el máximo inclusivo en 1024 bytes UTF-8 del JSON serializado por mensaje. La envoltura del canal se mide aparte. En la Band 10 con Notify, David confirmó la presentación de ambas fases. La pareja de ensayo 1.0.2 devolvió los cinco JSON íntegros a Android. El SDK expuso el JSON enviado y el objeto de retorno. El tamaño de la envoltura de salida queda sin medir. [Estados de serie y descanso](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/97) · [Ensayo de frontera](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/99)

| Envío | JSON móvil → Band (bytes) | JSON Band → móvil (bytes) | Envoltura recibida por Android (bytes) |
| --- | ---: | ---: | ---: |
| Serie | 187 | 187 | 239 |
| Descanso | 241 | 241 | 297 |
| Sonda inferior | 1023 | 1023 | 1079 |
| Máximo admitido por v1 | 1024 | 1024 | 1080 |
| Sonda fuera de contrato | 1025 | 1025 | 1081 |

1025 bytes fue el mayor JSON ensayado. El máximo que puede transportar Notify sigue sin determinar. La elección del canal de producción sigue pendiente en [G2](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/29).

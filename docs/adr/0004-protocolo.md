# ADR-0004: estado completo y confirmación en dos pasos

Estado: **propuesta** (se congela tras la PoC 4a).

- **Decisión:** JSON v1 con instantáneas completas y `rev`; comandos con `id`, `sid` y `rev`; `ack` aceptado y después confirmado por Hevy. Completar una serie nunca se reintenta solo.
- **Motivo:** un mensaje perdido se arregla con la siguiente instantánea, y uno duplicado o viejo no puede completar otra serie (RF-013 y RNF-014).
- **Contrato:** [protocolo](../../protocol/README.md).

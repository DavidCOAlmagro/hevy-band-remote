# ADR-0002: canal con la pulsera

Estado: **propuesta** (se decide en G2).

- **Decisión provisional:** quick app Vela + `system.interconnect` + SDK XMS oficial, a través de Mi Fitness sin modificar.
- **Alternativas, en orden:** B) `MediaSession` en el control de música; C) Gadgetbridge.
- **Rechazadas:** root o LSPosed, Mi Fitness modificado, firmware especial, Bluetooth directo y el AAR de Notify.
- **Consecuencias:** todo pasa por la interfaz `BandLink`. Si la PoC 4a falla con la app global se pasa a B. **No** se cambia de Mi Fitness ni se desvincula la pulsera sin aprobación del usuario.

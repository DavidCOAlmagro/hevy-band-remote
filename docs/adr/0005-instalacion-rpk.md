# ADR-0005: cómo instalar el RPK

Estado: **aceptada**. El propietario eligió AstroBox el 25 de noviembre de 2026 porque usa Spotify durante el entrenamiento y el plan B competiría por el control de música. [Decisión en #4](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/4#issuecomment-7165970238).

- **Vía elegida para las pruebas físicas:** AstroBox-NG descargado de sus releases oficiales y usado solo para instalar. Contraseña única y verificación en dos pasos en la cuenta Xiaomi.
- **Riesgos:** aplicación de terceros con credenciales o clave de la pulsera; rehace el emparejamiento Bluetooth; parte de su código es cerrada.
- **Otras vías:** MiBand Hack (web), Gadgetbridge y Notify; comparadas en [recursos](../research/RESOURCES.md).
- **Alternativa sin ese riesgo:** plan B, que no instala nada en la pulsera.
- **Norma:** ningún agente maneja credenciales, acepta emparejamientos ni pulsa Conectar.

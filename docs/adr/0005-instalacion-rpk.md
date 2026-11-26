# ADR-0005: cómo instalar el RPK

Estado: **aceptada**. El propietario eligió AstroBox el 25 de noviembre de 2026 porque usa Spotify durante el entrenamiento y el plan B competiría por el control de música. [Decisión en #4](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/4#issuecomment-7165970238).

- **Vía elegida para las pruebas físicas de producto:** AstroBox-NG descargado de sus releases oficiales y usado solo para instalar. Contraseña única y verificación en dos pasos en la cuenta Xiaomi.
- **Riesgos:** aplicación de terceros con credenciales o clave de la pulsera; rehace el emparejamiento Bluetooth; parte de su código es cerrada.
- **Otras vías:** MiBand Hack (web), Gadgetbridge y Notify; comparadas en [recursos](../research/RESOURCES.md).
- **Alternativa sin ese riesgo:** plan B, que no instala nada en la pulsera.
- **Norma:** ningún agente maneja credenciales, acepta emparejamientos ni pulsa Conectar.

## Excepción de ensayo: Notify (#87)

La PoC aislada de Notify puede usar Notify for Xiaomi para instalar su RPK únicamente con mensajes sintéticos y la autorización de prueba de ADR-0002. Esta excepción no reemplaza AstroBox como vía elegida para las demás pruebas físicas ni aprueba Notify como instalador del producto. La persona propietaria realiza en Notify la conexión, el emparejamiento, la instalación y la concesión de permisos; el agente no maneja cuentas ni acepta solicitudes.

El ensayo requiere el AAR personalizado de Notify en un entorno local, fuera de Git y de paquetes publicados. El SDK oficial de Xiaomi descargado para la #22/#23 no es un sustituto. Licencia, permisos Android, avisos y condiciones de distribución del AAR de Notify deben revisarse antes de integrarlo en el proyecto; hasta entonces no se añade como dependencia compartida ni se redistribuye. El éxito de instalación no demuestra por sí solo que Interconnect entregue mensajes en ambos sentidos ni que los controles de Spotify sigan funcionando; esos resultados físicos se registran por separado conforme a ADR-0002.

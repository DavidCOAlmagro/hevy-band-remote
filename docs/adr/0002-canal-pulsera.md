# ADR-0002: canal con la pulsera

Estado: **propuesta** (se decide en G2).

- **DecisiÃ³n provisional:** quick app Vela + `system.interconnect` + SDK XMS oficial, a travÃ©s de Mi Fitness sin modificar.
- **Alternativas, en orden:** B) `MediaSession` en el control de mÃºsica; C) Gadgetbridge.
- **Rechazadas para producciÃ³n:** root o LSPosed, Mi Fitness modificado, firmware especial, Bluetooth directo y el AAR de Notify.
- **Consecuencias:** todo pasa por la interfaz `BandLink`. La elección de ruta para esta Band se detalla abajo. **No** se cambia de Mi Fitness ni se desvincula la pulsera sin aprobaciÃ³n del usuario.

## ExcepciÃ³n de ensayo: Notify (#87)

Se autoriza Ãºnicamente una PoC aislada de `system.interconnect` con Notify como instalador y puente Android. No cambia la decisiÃ³n provisional ni selecciona Notify para el producto; la selecciÃ³n final permanece pendiente de G2. La PoC usa textos y mensajes sintÃ©ticos y mantiene la #22 como ensayo del ejemplo y SDK oficiales de Xiaomi.

La guÃ­a de [Notify para desarrollo VelaJS](https://www.mibandnotify.com/xiaomi-mi-band/notify-xms-app-instructions.php) identifica su `xms-wearable-lib_1.4_release.aar` como una biblioteca personalizada para la conexiÃ³n de Notify e indica que el AAR oficial de Xiaomi no la sustituye. Por tanto, el AAR de Notify es distinto del obtenido por la #23: debe adquirirse por separado para el ensayo, permanecer local y fuera de Git, no incluirse en artefactos distribuidos y no convertirse todavÃ­a en una dependencia del proyecto. Antes de cualquier incorporaciÃ³n futura hay que revisar y documentar su licencia, permisos Android, avisos y condiciones de redistribuciÃ³n. Esta revisiÃ³n no da por satisfechos esos requisitos.

## Ruta local de Notify para la Band 10

Se selecciona Notify como canal candidato para desarrollar y medir la integración local en la Band 10 con HyperOS 3.2.7. La decisión de producción corresponde a G2 (#29). El propietario verificó que la pulsera recibió el mensaje del móvil y que Android recibió el ACK correlacionado al enviar un objeto desde Vela. Con texto plano, la Band devolvió `202 invalid data`. También verificó pausa, reanudación y siguiente en Spotify con Notify conectado. [Mensajes en ambos sentidos](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/93#issuecomment-7205084140) · [Controles de Spotify](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/29#issuecomment-7205139583)

| Issue | Criterio para la ruta Notify |
| --- | --- |
| #22 | Sigue documentando la prueba específica con Mi Fitness y el SDK oficial. Para la ruta Notify, la evidencia equivalente de transporte básico está en #91 y #93. |
| #26 | Usar el mapa de Hevy de #13. Medir la entrega de ejemplos representativos y del mayor mensaje del contrato con la envoltura de Notify antes de congelar el protocolo. Registrar tamaños en bytes UTF-8 en ambos sentidos. |
| #27 | Sobre la pareja Notify, medir 50 idas y vueltas con respuesta automática correlacionada y reloj monotónico en Android. Repetir tras 10 minutos de bloqueo. Anotar mediana, p95, pérdidas y tiempo de reconexión en cinco ciclos Bluetooth. Repetir la recuperación al cerrar y abrir Notify y la app de la pulsera. Registrar las versiones y los plazos usados para declarar pérdidas. |
| #29 | Evaluar las mediciones y los límites de #26 y #27, los permisos efectivos y las condiciones de uso y redistribución del AAR antes de decidir el alcance de adopción. La biblioteca y las compilaciones de prueba se mantienen locales. |
| #33 | Una vez aceptado el canal y disponibles #30 y #31, reutilizar el ejecutor validado en #14. Confirmar la serie vigente en la pulsera, rechazar una revisión antigua y verificar que un doble toque ejecuta como máximo una acción. La prueba física con Hevy corresponde a #34. |

La instrumentación de #26 y #27 puede empezar con mensajes sintéticos sin esperar a la vuelta a Mi Fitness. Para medir el tiempo de transporte, el ACK automático se genera al recibir el mensaje en la pulsera. La prueba manual con **Reply** incluye el tiempo de reacción de la persona y se conserva como evidencia funcional. La persona propietaria realiza el ensayo físico, acepta permisos y controla el emparejamiento.

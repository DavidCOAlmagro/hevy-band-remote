# band-link

Kotlin puro (sin Android). Es la costura entre la app y la pulsera: mueve bytes y dice si la
pulsera está al alcance. No interpreta mensajes.

- `BandLink`: `open(listener)`, `close()`, `send(bytes)`. Todo en el hilo principal.
- `ChannelController`: abre el enlace al empezar el entrenamiento y lo cierra al acabar. Si se
  corta, no abre o no responde en 20 s, reintenta esperando 1, 2, 4, 8 y luego 10 s. Al cerrar no
  deja ningún temporizador. Sin entrenamiento no hace nada.
- `SimulatedBandLink`: enlace de pruebas, sin pulsera.

**No hay implementación real aquí.** El adaptador de Xiaomi (XMS/Notify) necesita una biblioteca
que no se puede publicar ([ADR-0002](../../docs/adr/0002-canal-pulsera.md)), así que vive fuera de
Git. Quien lo añada implementa `BandLink`, asigna `BandChannel.linkFactory` antes de arrancar la
app y no toca `core`.

Pruebas: `./gradlew :band-link:test` (reloj simulado; incluye 20 cortes → 20 reconexiones).

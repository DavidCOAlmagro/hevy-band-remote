# ADR-0008: pila técnica

Estado: **propuesta**.

- **Decisión:** Android en Kotlin con Gradle (JDK 17 o 21) y `minSdk 31`, que aporta `PendingIntent.isActivity()` e `isAuthenticationRequired()`. Pulsera en Vela JS con `aiot-toolkit` 2.0.5, la versión de los proyectos de referencia, y compilación a bytecode (`--enable-jsc`, `@aiot-toolkit/jsc`): padel-band avisa de que la Band 10 se bloquea sin ella.
- **Dependencias nuevas:** solo con justificación en la PR.

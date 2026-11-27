# Core Android

Módulo Kotlin/JVM para el [protocolo v1](../../protocol/README.md) y la
recepción de comandos en el móvil.

- `ProtocolCodec` lee y escribe el JSON del protocolo en UTF-8. Comprueba el
  máximo de 1024 bytes antes de interpretar los mensajes recibidos e ignora los
  campos desconocidos. El resultado distingue un mensaje inválido de una
  versión ajena al contrato. Los enteros admiten precisión arbitraria dentro
  del tamaño del mensaje. Para acotar la memoria, una forma exponencial que
  se expande a más de 4096 dígitos se descarta.
- `CommandGate` recibe la instantánea vigente, un reloj monotónico y un
  generador de identificadores del móvil. Comprueba sesión, revisión y
  disponibilidad. Conserva los ACK recientes y permite despachar un único
  comando a la vez. El consumidor envía el ACK inicial antes de despachar y
  notifica el resultado con la misma instancia del ACK aceptado para correlacionarlo.
- El consumidor actualiza la instantánea al cambiar el estado y programa la
  comprobación del plazo de 3 s. Al reconectar proporciona el nuevo `sid`.
  El módulo se prueba con tiempo y estados simulados.

## Pruebas

Desde `android/`, ejecuta `./gradlew :core:test` o
`.\gradlew.bat :core:test` en PowerShell. Los tests cargan los ejemplos
originales del contrato. Gradle genera los informes JaCoCo en
`core/build/reports/jacoco/test/` y exige al menos el 80 % de cobertura de
líneas del módulo.

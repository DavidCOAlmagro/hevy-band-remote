# Ensayo local de estados por Notify

La [issue #97](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/97)
mide dos estados sintéticos conforme al [ADR-0002](../../docs/adr/0002-canal-pulsera.md).
Android cambia el identificador de cada envío y manda el JSON UTF-8 de la plantilla
correspondiente. Vela muestra los campos de la fase y devuelve automáticamente
el texto original en el objeto `{ str: texto }` de Notify. El descanso muestra
la instantánea de 87 de 90 segundos. La medición del mensaje máximo corresponde
a la #26.

## Preparación local

- Parte de las copias privadas de los ejemplos Android y Vela que funcionaron en
  la #93 y la #91. Conserva el paquete `com.xiaomi.xms.wearable.demo`, las
  firmas compatibles con la prueba anterior y la biblioteca local de Notify.
  La pareja preparada para la #97 usa el código de versión 2 y la versión
  1.0.1. Se instala como actualización de las demos anteriores del mismo paquete.
- En Android, copia `android/MessageFragment.kt` y `android/StateEcho.java`
  a `app/src/main/java/com/xiaomi/xms/wearable/demo/ui/message`. Copia
  `protocol/examples/ok-state-set.json` y `protocol/examples/ok-state-rest.json`
  a `app/src/main/assets`. Ejecuta `gradle --offline :app:assembleDebug` con JDK 17.
  Gradle genera un APK con su firma de depuración. Para actualizar la demo
  anterior, vuelve a firmarlo con la clave y el certificado de la pareja
  Notify. Convierte la clave local con
  `openssl pkcs8 -topk8 -nocrypt -in <private.pem> -outform DER -out <key.pk8>`,
  firma con
  `apksigner sign --key <key.pk8> --cert <certificate.pem> --out <signed.apk> <app-debug.apk>`
  y elimina el PKCS#8 temporal. Compara el SHA-256 del certificado del APK
  firmado y del APK anterior con `apksigner verify --print-certs`.
- En Vela, copia `vela/index.ux` a `src/pages/index/index.ux`. Ejecuta
  `aiot build --enable-jsc` desde el ejemplo.
- Desde la raíz del repositorio, verifica la pareja con
  `python tools/check_notify_demo.py <apk> <rpk> --build-tools <build-tools>`.
  Conserva las compilaciones y las firmas en local.

## Simulaciones

Desde la raíz del repositorio, usando un directorio temporal para las clases:

```text
node --test poc/notify-state/tests/index.test.cjs
javac -encoding UTF-8 -d <classes> poc/notify-state/android/StateEcho.java poc/notify-state/tests/StateEchoTest.java
java -cp <classes> com.xiaomi.xms.wearable.demo.ui.message.StateEchoTest
```

El enlace simulado de Vela recibe ambas plantillas, comprueba su presentación
y captura el objeto enviado. La prueba Android simula ecos exactos, ajenos,
truncados y alterados, incluidos caracteres multibyte.

## Prueba física

1. Instala el APK local en Android y carga el RPK en la Band desde Notify.
   Abre **Notify state** en la pulsera y **Message → Connect** en el móvil.
   Espera a que Android muestre **Receiver ready**.
2. Pulsa **Send set**. La pulsera debe mostrar **Set**, **Press banca**,
   **Set 2 / 4** y **60 kg · 8 reps**. Comprueba que Android muestra
   **Exact echo** y que coincide el identificador `p-…` en ambas pantallas.
3. Pulsa **Send rest**. Comprueba **Rest**, **Press banca**, **Set 3 / 4** y
   **87 / 90 s** en la pulsera, y **Exact echo** en Android con el nuevo
   identificador. Para cada fase registra **TX state**, **RX state** y
   **RX Notify envelope**. TX y RX del estado deben coincidir. El tercer
   tamaño incluye el objeto JSON de retorno de Notify.
4. Si hay un fallo o pasan cinco segundos sin eco exacto, anota el estado de
   las dos pantallas. Si saliste de la demo, vuelve a abrirla y pulsa **Connect**
   antes del siguiente intento.

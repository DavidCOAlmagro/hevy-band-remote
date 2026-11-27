# Ensayo local de estados por Notify

La [issue #99](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/99)
ensaya la frontera de 1024 bytes del JSON UTF-8 con la Band 10 por Notify, según
el [ADR-0002](../../docs/adr/0002-canal-pulsera.md). Conserva los dos estados
sintéticos de la [#97](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/97).
Android asigna un identificador a cada envío. Las sondas de tamaño parten del
estado de serie, con un nombre de ejercicio multibyte y un campo de relleno
que Vela ignora al mostrar el estado. Vela devuelve automáticamente el texto
original en el objeto `{ str: texto }` de Notify. La sonda de 1025 bytes sirve
de control de transporte fuera del límite de ensayo. La #26 decide el límite
definitivo del contrato.

## Preparación local

- Parte de las copias privadas de los ejemplos Android y Vela que funcionaron en
  la #93 y la #91. Conserva el paquete `com.xiaomi.xms.wearable.demo`, las
  firmas compatibles con la prueba anterior y la biblioteca local de Notify.
  La pareja para la #99 usa la versión 1.0.2 y el código de versión 3. Se instala
  como actualización de las demos anteriores del mismo paquete.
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

El enlace simulado de Vela recibe ambas plantillas y las sondas de 1023, 1024 y
1025 bytes UTF-8. Comprueba la presentación de los estados y el eco íntegro del
JSON. La prueba Android simula ecos exactos, ajenos, truncados y alterados,
incluidos caracteres multibyte.

## Prueba física

1. Instala el APK local en Android y carga el RPK en la Band desde Notify.
   Abre **Notify state** en la pulsera y **Message → Connect** en el móvil.
   Espera a que Android muestre **Receiver ready**.
2. Pulsa **Send set**. La pulsera debe mostrar **Set**, **Press banca**,
   **Set 2 / 4** y **60 kg · 8 reps**. Comprueba que Android muestra
   **Exact echo** y que coincide el identificador `p-…` en ambas pantallas.
3. Pulsa **Send rest**. Comprueba **Rest**, **Press banca**, **Set 3 / 4** y
   **87 / 90 s** en la pulsera, y **Exact echo** en Android con el nuevo
   identificador.
4. Pulsa **Send 1023 bytes**, **Send 1024 bytes** y **Send 1025 bytes**, de uno
   en uno. Desplázate hasta el resultado en Android si queda debajo de los
   botones. Espera el resultado de cada sonda antes de iniciar la siguiente.
   Si la Band recibe la sonda, debe mostrar **Set**, **Press banca · probe**,
   **Set 2 / 4**, **60 kg · 8 reps** y el identificador del intento. El control
   de 1025 bytes queda fuera del borrador del contrato.
5. Anota el resultado de las cinco pruebas antes de que se borre al iniciar
   otro envío. Usa el identificador del móvil para distinguir en la Band la
   sonda actual de la anterior. Si saliste de la demo, vuelve a abrirla y
   pulsa **Connect** antes de continuar.

| Envío | Identificador | TX state (bytes) | RX state (bytes) | RX Notify envelope (bytes) | Resultado en Android y en la Band |
| --- | --- | --- | --- | --- | --- |
| Serie | | | | | |
| Descanso | | | | | |
| 1023 bytes | | | | | |
| 1024 bytes | | | | | |
| 1025 bytes | | | | | |

**TX state** es el tamaño del JSON interior que Android entrega al SDK.
**RX state** es el tamaño del JSON extraído de `str` en el retorno. **RX Notify
envelope** cuenta los bytes que recibe Android, incluido el objeto de retorno
de Notify. El SDK no expone aquí los bytes de la envoltura de envío. Para cada
eco exacto, los tamaños de TX y RX del estado deben coincidir.

Si Android muestra **Send failed**, **Altered echo**, **Invalid echo** o
**Invalid UTF-8**, copia el mensaje y los tamaños visibles. Un **Altered
echo** con **RX state** menor que **TX state** es compatible con un truncado.
Si solo aparece un tamaño de recepción en el aviso de retorno inválido,
regístralo como tamaño de la envoltura y deja **RX state** como no disponible.
Si aparece **No exact echo within 5 s** sin ningún detalle de recepción,
registra «sin eco» y deja los tamaños RX como no disponibles. Anota también el
estado y el identificador que muestre la Band.

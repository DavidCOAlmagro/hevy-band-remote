# Quick app Vela

La sonda #20 abre una sola página para la pantalla de 212×520 de la Xiaomi Smart Band 10. La variante «Hello, world!» de la PoC #18 se puede compilar desde la revisión de su PR. El gesto atrás usa el comportamiento de Vela y el botón «Exit» llama a `this.$app.exit()`. [Variante Hello World](https://github.com/DavidCOAlmagro/hevy-band-remote/pull/56) · [Gesto atrás](https://iot.mi.com/vela/quickapp/en/guide/framework/script/lifecycle.html) · [API de salida](https://iot.mi.com/vela/quickapp/en/guide/framework/script/global-data-method.html)

## Lecturas de la sonda

- **Vibrate short** y **Vibrate long** llaman a `vibrator.vibrate` con los dos modos documentados. «Sent» indica que la llamada terminó sin excepción. Anota si sentiste la vibración en cada modo. [Vibración](https://iot.mi.com/vela/quickapp/en/features/system/vibrator.html)
- **Keep screen on** y **Allow sleep** activan y desactivan la solicitud. La línea de estado muestra si la API la aceptó, falló o sigue pendiente. Mide si la pantalla se apaga; el soporte en la Band 10 sigue por comprobar. Al salir, la sonda solicita desactivar el modo si llegó a probarse. [Pantalla](https://iot.mi.com/vela/quickapp/en/features/system/brightness.html)
- **Start** muestra la hora local del primer inicio, guardada en el almacenamiento de la app. **Elapsed** se calcula a partir de ese instante y se actualiza al volver a la página. **Ticks** cuenta cuántas veces se ejecutó el temporizador de un segundo durante la vida de la página. Compara ambos antes y después de apagar la pantalla o salir un minuto. Al crear otra página, los ticks empiezan en cero. Si falla el almacenamiento, la pantalla muestra el error y el reloj sigue usando el inicio de esa apertura. [Almacenamiento local](https://iot.mi.com/vela/quickapp/en/features/data/storage.html) · [Segundo plano](https://iot.mi.com/vela/quickapp/en/guide/framework/other/background-running.html)
- **onShow**, **onHide** y **onDestroy** muestran la hora local del último evento observado. Tras salir y volver a abrir, la sonda lee la última marca guardada de `onDestroy`. `--:--:--` indica que la sonda aún carece de una marca para ese evento. La escritura al destruir la página depende de que Vela complete el guardado. [Ciclo de vida](https://iot.mi.com/vela/quickapp/en/guide/framework/script/lifecycle.html)

La prueba física #21 corresponde a la persona propietaria. Allí se comprueban el encaje y la lectura de la página, las dos vías de salida, las vibraciones, el temporizador y la pantalla.

## Pruebas y compilación local

Desde `wearable/`, con Node.js 24 y npm:

```sh
npm test
npm ci
npm run build
python scripts/check-rpk.py
```

`npm test` revisa el manifest, el código de salida y el fallo de la compilación local si faltan los archivos de firma. También ejecuta el script de la sonda con reloj, almacenamiento, vibrador y pantalla simulados.

Antes de `npm run build`, coloca tu par de firma de depuración en `sign/debug/private.pem` y `sign/debug/certificate.pem`. El comando exige ambos archivos y rechaza el certificado de ejemplo del toolkit. La gestión del par de firma corresponde a la #19. Tanto `sign/` como el RPK generado en `dist/` quedan fuera de Git.

La compilación usa `aiot-toolkit` 2.0.5 y `@aiot-toolkit/jsc` 1.0.10 con `--enable-jsc`. CI usa únicamente la firma pública de ejemplo, marca el RPK como **no instalable** y comprueba que el paquete contiene bytecode `.jsc` y cero archivos `.js`. El RPK se conserva solo durante el job. [Parámetros de compilación de Xiaomi](https://iot.mi.com/vela/quickapp/en/guide/start/toolkit-params.html)

## Cliente del protocolo v1

El cliente de `src/common/protocol-client.js` consume el JSON interior del
[protocolo v1](../protocol/README.md). La integración proporciona el envío, un
reloj monotónico local y funciones para programar y cancelar temporizadores.
Para las pruebas, un móvil simulado responde a los mensajes y un reloj
controlado dispara los plazos.
Los campos enteros se comprueban dentro del rango exacto de JavaScript.

- `connect()` inicia el saludo. Tras el `welcome` correlacionado, pide una
  instantánea completa de la sesión nueva. `disconnect()` descarta la sesión y
  sus temporizadores.
- `setVisible(visible)` controla los pings. Con la sesión activa, envía uno
  cada 15 s y usa un plazo de 5 s por pong. El cliente pasa a desconectado
  tras dos respuestas ausentes.
- `command(action)` devuelve si se envió la acción. Admite una orden en
  vuelo, ignora los toques durante 1,5 s y espera hasta 5 s por el ACK final.
  Ante un resultado dudoso pide un estado nuevo sin reenviar la orden.
- `snapshot()` devuelve la conexión, la sesión, el estado completo, el
  descanso restante según el reloj local y el resultado del comando.
  La función opcional `onChange(snapshot)` recibe las transiciones.

`npm test` incluye los casos de doble toque, reconexión, ACK, espera,
cuenta atrás y pérdida de enlace. La página de la sonda todavía no usa el
cliente. Esta etapa valida el protocolo con un móvil simulado.

## Confirmación de serie simulada

`src/common/set-confirmation.js` usa el cliente v1 para preparar una
confirmación con el ejercicio y la serie que se están mostrando. Al
confirmar, comprueba que la sesión y la revisión siguen vigentes. Un cambio
de serie o una reconexión invalida la confirmación anterior. Cancelar o
confirmar por segunda vez no envía otro comando.

Las pruebas ejecutan el cliente real con un móvil simulado y distinguen el
ACK inicial de la confirmación final. La pantalla local se puede probar con el RPK de ensayo. El canal con datos reales sigue pendiente.

## Pantalla de entrenamiento (MVP)

`pages/live` es ahora la entrada de la app (la sonda sigue en `pages/index`; para repetirla, pon
`router.entry` en `pages/index`). Los botones son de la
[#41](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/41).

- `src/common/workout-view.js` convierte la instantánea del protocolo en una de ocho vistas: sin
  canal, desconectado, conectando, actualizando, sin entrenamiento, formato desconocido, serie y
  descanso. Recorta el ejercicio a 26 caracteres con «…» y muestra peso y repeticiones, solo
  repeticiones o el tiempo previsto. Cada vista cabe en 212×520 con sus botones (lo comprueba
  `workout-view.test.mjs`).
- `src/common/workout-screen.js` une el cliente del protocolo con la vista. La cuenta atrás del
  descanso corre con el reloj local y se corrige con cada `state`. Con la pantalla oculta no hay
  temporizadores; al mostrarla pide un estado nuevo. Si se pierde el enlace, reintenta cada 5 s
  (10 s si nadie contesta al saludo) mientras se ve. Si un estado pedido no llega en 5 s o un envío
  falla, da el enlace por perdido y vuelve a saludar. La pulsera no puede enviar hasta que recibe algo,
  así que también saluda al recibir el aviso `hevy-notify-probe-v1` del móvil (si ya estaba conectada, pide
  el estado).
- `src/common/channel.js` es la única pieza que sabe cómo llegar al móvil. Esta compilación pública no
  declara `system.interconnect`, así que devuelve «sin canal» y la pantalla lo dice. Una compilación
  privada la sustituye por `poc/notify-hevy/vela/channel.js` y añade esa capacidad a su manifiesto.

### Botones y confirmación (#41)

- Solo se dibujan las acciones que el móvil anuncia y que corresponden a la fase: **Completar** en
  la serie; **Omitir**, **−15 s** y **+15 s** en el descanso. Miden al menos 60 px de alto. **Omitir** ocupa
  el sitio de **Salir**, que cierra la app en las demás vistas.
- **Completar** no envía nada: abre la pregunta «¿Completar?» con el ejercicio y la serie. **Cancelar** ocupa el sitio
  de **Completar** (e ignora la segunda mitad de un doble toque) y **Confirmar** queda en otra fila. Si Hevy cambia
  mientras tanto, la pregunta no se mueve y al confirmar dice «La serie cambió» sin enviar nada.
- Cada toque lleva la revisión y la sesión que se veían. Si el móvil ya cambió, no se envía nada y
  se redibuja. Con un comando en camino los botones se apagan y la pantalla dice «Enviando…».
- Al terminar (Hecho, Sin confirmar, Rechazado o Error) hay una vibración corta y el texto
  desaparece a los 3 s. Si la vibración falla, el resultado se muestra igual.
- Los comandos no se reenvían solos; el cliente ya limita a uno en vuelo y 1,5 s entre toques.
  `workout-screen.test.mjs` simula 50 dobles toques y comprueba que salen 50 comandos como mucho.

## Prueba de pantalla en la Band

Abre **Serie simulada** en la sonda. La pantalla empieza en **Press banca**,
**Serie 2 de 4**, con **Acciones: 0**. Pulsa **Completar** y luego pulsa
**Confirmar** dos veces seguidas. La confirmación aparece en una posición
distinta de **Completar**. El resultado esperado es **Serie 3 de 4**,
**Acciones: 1** y **Serie confirmada**. Comprueba que **Cancelar** conserva
la serie y el contador, y que **Salir** cierra la app.

El teléfono de prueba está simulado dentro de la pulsera. Esta prueba
comprueba la pantalla, la confirmación y el doble toque con datos sintéticos.
El RPK local puede configurarse con esta página como entrada y un paquete
de ensayo separado para instalarlo junto a la sonda.

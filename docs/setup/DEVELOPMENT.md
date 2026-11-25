# Guía de desarrollo: cómo hacer las dos apps

Etiquetas como en [FINDINGS](../research/FINDINGS.md): **[V]** documento oficial o código leído, **[T]** otro proyecto lo probó en un dispositivo, **[D]** visto en los dispositivos del proyecto, **[H]** hipótesis. **Nada de esta guía se ha compilado todavía aquí**: los comandos salen de las fuentes citadas.

## 1. Qué hace falta

| Herramienta | Para qué | Nota |
| --- | --- | --- |
| JDK 17 o 21 | Compilar Android | codex-quota-band usa 17 y miband-dev 21 [V]. Un JDK más nuevo puede no valer [H] |
| Android SDK | Compilar e instalar | Issue #5 |
| ADB | Instalar y leer logs | `Google.PlatformTools` en winget |
| Node.js | Compilar la app Vela | Versión 18+ en codex-quota-band [V] |
| OpenSSL en `PATH` | Generar la identidad de firma | Windows PowerShell 5.1, issue #19 |
| [AIoT-IDE](https://iot.mi.com/vela/quickapp/en/tools/) | Emulador oficial | Opcional |

## 2. La pareja APK + RPK

[V] `interconnect` solo conecta una app Android y una quick app que compartan **nombre de paquete y firma** ([documentación](https://iot.mi.com/vela/quickapp/zh/features/network/interconnect.html)).

`tools/new-signing-identity.ps1` genera una sola clave y un solo certificado en los dos formatos. Desde la raíz del repositorio, elige una carpeta nueva bajo un directorio privado que ya exista fuera de cualquier checkout de Git.

```powershell
powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/new-signing-identity.ps1 -OutputDirectory "$env:USERPROFILE\hevy-band-signing"
```

El script pide la contraseña del PKCS#12 con entrada oculta. Usa una contraseña larga de 6 a 128 caracteres ASCII imprimibles y guárdala en tu gestor de contraseñas. Para Android usa `hevy-band-remote.p12` con el alias `hevy-band-remote` y la misma contraseña para el almacén y la clave. Para Vela, el script copia `private.pem` y `certificate.pem` a `wearable/sign/debug` y `wearable/sign/release`. Esas rutas están ignoradas por Git. Si ya existe la carpeta de salida o alguno de los PEM de Vela, el script falla y conserva los archivos existentes.

Guarda una copia cifrada de la carpeta externa y conserva la contraseña del PKCS#12 en el gestor. `private.pem` contiene la clave privada sin cifrar. Mantén la carpeta externa y el checkout con acceso privado y evita guardarlos en ubicaciones compartidas. Para recuperar la identidad, restaura el PKCS#12 y copia los dos PEM de la copia de seguridad a ambos directorios de Vela. Perder la clave obliga a reinstalar ambas apps. [ADR-0006](../adr/0006-firma-e-identidad.md)

Si faltan los PEM, aiot-toolkit puede usar su propia clave pública de ejemplo [T]. La compilación instalable debe fallar en ese caso.

## 3. App de la pulsera (Vela JS)

### 3.1 Proyecto y compilación

[V] Comandos de [aiot-toolkit](https://iot.mi.com/vela/quickapp/en/tools/toolkit/start.html): `npm create aiot`, `aiot start` (emulador), `aiot build`, `aiot release`.

> **Importante [T]:** según padel-band, la Band 10 **se bloquea con un RPK de JavaScript sin compilar**. Hay que compilar a bytecode con `aiot build --enable-jsc` y el paquete `@aiot-toolkit/jsc`. Una prueba de CI debe comprobarlo. Afecta a la issue #18.

Manifest orientativo, basado en el de codex-quota-band (probado en Band 10 [T]):

```json
{
  "package": "io.github.davidcoalmagro.hevybandremote",
  "name": "Hevy Remote",
  "versionName": "0.0.1",
  "versionCode": 1,
  "minPlatformVersion": 1200,
  "icon": "/common/logo.png",
  "simulationVersion": "default",
  "deviceTypeList": ["watch"],
  "features": [
    { "name": "system.interconnect" },
    { "name": "system.vibrator" },
    { "name": "system.brightness" },
    { "name": "system.app" }
  ],
  "config": { "logLevel": "log", "designWidth": 212 },
  "router": { "entry": "pages/index", "pages": { "pages/index": { "component": "index" } } }
}
```

`minPlatformVersion` vale 1000 en padel-band, 1100 en hermes-skill y 1200 en codex-quota-band: está sin decidir. `deviceTypeList` debe ser `watch`; con `band` la instalación falla [T].

### 3.2 Comunicación

[V] `interconnect.instance()` devuelve la conexión. Se usan `onopen`, `onclose`, `onerror`, `onmessage`, `getReadyState`, `diagnosis` y `send`.

| Código | Significado [V] |
| --- | --- |
| `getReadyState` 1 / 2 | Conectado / desconectado |
| `diagnosis` 0 | Correcto |
| 204 | Tiempo agotado |
| 1000 | Otro error |
| 1001 | La app del móvil no está instalada |
| 1006 | Conexión cortada |

En codex-quota-band el 1001 se muestra como "hay que volver a autorizar" [V código].

### 3.3 Ciclo de vida

- [V] En segundo plano la app se detiene, salvo audio, descarga o geolocalización. No usar esas vías como truco.
- [V] Los timers de una página no se ejecutan tras destruirla. Parar timers y anular callbacks en `onHide` y `onDestroy`.
- [T] codex-quota-band tuvo cierres al reabrir por callbacks viejos: usar un contador de generación para ignorarlos.
- [T] Reinstalar no sustituye a la app que está abierta: hay que cerrarla en la pulsera y abrirla de nuevo.
- [T] `launchWearApp` abre la app desde el móvil, pero no enciende la pantalla (MiNavigateRing, Band 9) y tapa lo que se esté viendo.

### 3.4 Interfaz en 212×520

- **Siempre debe poderse salir.** miband-dev avisa de que en Band 9 Pro y 10 Pro el gesto atrás no hace nada en apps de una página. Implementar salida propia con `system.app` y probarla antes de cerrar el instalador [T].
- Botones de 60 px o más, y ninguno en la zona superior (cristal roto en la pulsera de pruebas [D]).
- [T] Medidas de miband-dev (Band 11, misma pantalla que la 10): la línea de texto ocupa unas 1,33 veces el tamaño de letra. En una caja más baja que la línea, el texto se corta por abajo. Un texto más ancho que su caja se parte o se corta.
- [T] No enlazar `class` a expresiones que cambian cada segundo: reinicia las animaciones. Para la cuenta atrás, cambiar solo el texto.
- [V] `vibrator.vibrate({ mode: 'short' | 'long' })` sí; `start` y `stop` no están soportados en Band 10.
- [H] `brightness.setKeepScreenOn` por comprobar; padel-band y wrist-navigation lo usan.

## 4. App Android

### 4.1 Leer Hevy

1. `NotificationListenerService`. La primera línea descarta todo paquete que no sea `com.hevy`.
2. Reconocer la notificación por canal `FOREGROUND_SERVICE_NOTIFICATION_CHANNEL_ID` y categoría `workout` [D].
3. Contar acciones: 1 = serie, 3 = descanso [H].
4. Datos: título y texto son `null` [D]. Inflar `bigContentView` y `contentView` con `RemoteViews.apply()` en el hilo principal y recorrer el árbol [H].
5. Ignorar publicaciones repetidas: Hevy parece republicar muy a menudo [H].

### 4.2 Ejecutar una acción

- Releer la notificación **vigente** y comprobar la fase justo antes. La acción 0 es "Completar serie" o "Omitir" según la fase [D].
- Nunca por texto: está traducido.
- Comprobar `isAuthenticationRequired()`.
- `actionIntent.send()` y tratar `CanceledException`.
- No hay `ACK` de Hevy: se confirma viendo cambiar la notificación.

### 4.3 Hablar con la pulsera (SDK XMS 1.4)

[V] Pasos de la guía oficial y del puente de codex-quota-band:

1. `Wearable.getNodeApi(ctx).connectedNodes` → nodo. Solo hay un dispositivo a la vez.
2. `nodeApi.isWearAppInstalled(nodeId)`.
3. `authApi.checkPermissions` y, si falta, `requestPermission(nodeId, DEVICE_MANAGER, NOTIFY)`. Sin la quick app instalada, el ejemplo oficial devolvió `APP not installed` [T].
4. `messageApi.addListener(nodeId, …)` y `nodeApi.subscribe(nodeId, ITEM_CONNECTION, …)`.
5. `messageApi.sendMessage(nodeId, bytes)`. La guía usa 1024 bytes de ejemplo; el máximo real no consta.
6. Opcional: `nodeApi.launchWearApp(nodeId, "/pages/index")` y `notifyApi.sendNotify(nodeId, titulo, texto)`, que hizo vibrar una Band 10 [T].

Problemas conocidos [T]:

| Problema | Qué hacer |
| --- | --- |
| Al reiniciarse Mi Fitness se pierde el listener sin aviso, aunque enviar siga funcionando | Quitar y volver a añadir el listener al abrir la app y cada cierto tiempo |
| Añadirlo dos veces da "you have registered" | Tratarlo como ya registrado, no como desconexión |
| `not bond` al llamar demasiado pronto | Esperar al servicio antes de usar la API [V: excepción presente en el SDK] |
| "Enviado" no significa "recibido" | Solo cuenta el `ack` de la pulsera |
| El fabricante congela Mi Fitness con pantalla apagada | Batería sin restricciones y autoinicio en ambas apps |
| Android limita el segundo plano | wrist-navigation usa un servicio `connectedDevice` con `BLUETOOTH_CONNECT` y wakelock solo durante la actividad |

El manifest del SDK ya declara `queries` para `com.xiaomi.wearable` y `com.mi.health` [V].

### 4.4 Plan B: MediaSession

[V] El control de música de la Band 10 muestra canción y artista, y tiene anterior, siguiente, pausa y volumen. [H] Con una `MediaSession` propia: título = ejercicio y serie, artista = peso × reps, pausa = completar y siguiente = omitir. Competirá con la música real. Issue #28.

## 5. Instalar y probar

APK: `adb install -r app.apk`, acceso a notificaciones y, si Android lo bloquea, "Permitir ajustes restringidos". RPK: ver [USER_SETUP](USER_SETUP.md) §3.3 y [ADR-0005](../adr/0005-instalacion-rpk.md). Los agentes **no** tocan dispositivos.

Probar sin dispositivos: `core` en JVM, `HevySource` y `BandLink` simulados, la lógica Vela en Node y los ejemplos de `protocol/examples`. padel-band y codex-quota-band prueban la página compilada con `interconnect` simulado.

Logs del canal [T]: filtrar `AppLinkLog` y `xms.wearable` en logcat, revisando que no haya datos personales.

## 6. Orden recomendado

#7 → #18 → #23 → #19 → #8 → #9 → #10 → #11 → #20, y parar en las pruebas físicas. Motivos en el [plan](../architecture/PLAN.md).

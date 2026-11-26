# Investigación técnica

Fecha: 2026-11-25. Etiquetas: **[V]** verificado en fuente primaria (documento oficial o código leído),
**[T]** afirmado por un tercero con prueba en dispositivo real, no reproducido por nosotros,
**[H]** hipótesis y **[D]** observado en los dispositivos del proyecto. En los dispositivos del proyecto se han hecho las lecturas y observaciones manuales de §3.5.

## 1. Hevy en Android

| Afirmación | Nivel | Fuente |
| --- | --- | --- |
| Live Activity existe en Android y funciona en la versión gratuita | [V] | [Hevy][hevy] |
| Muestra ejercicio, siguiente serie, peso y reps previstos, duración y descanso | [V] que Hevy lo dice | [Hevy][hevy] |
| Permite completar la serie, ±15 s de descanso y saltarlo, con el móvil bloqueado | [V] documentación de Hevy; [D] botones observados en §3.5 | [Hevy][hevy] |
| Peso, reps y RPE **se editan en la app**, no en el widget | [V] | FAQ de [Hevy][hevy] |
| Paquete Android `com.hevy` | [V] | Enlace a Google Play en [Hevy][hevy] |
| Estructura interna de la notificación (extras, acciones, RemoteViews, cronómetro) | **Parcialmente observada** | §3.5 y PoC 1 |

No se encontró ningún proyecto público que lea o accione la notificación de Hevy. El centro de ayuda de Hevy
devuelve 403 a clientes automáticos: solo se consultó la página pública de la función. La API oficial y los
parches del APK de Hevy quedan descartados por las restricciones del proyecto.

## 2. Android: leer y accionar notificaciones

| Hecho | Nivel | Consecuencia |
| --- | --- | --- |
| `NotificationListenerService` recibe notificaciones de otras apps tras permiso manual; admite `requestRebind` | [V] [docs][nls] | Vía principal. Filtrar por paquete antes de leer nada |
| Se ignora en perfil de trabajo | [V] [docs][nls] | Hevy debe estar en el perfil personal |
| `Notification.Action` expone `actionIntent` e `isAuthenticationRequired()` | [V] [docs][act] | Lo segundo dice si hay que desbloquear. Clave en la PoC 2 |
| `RemoteViews.apply()` es API pública para inflar vistas | [V] la API; [D] extracción en la PoC 1 | Si el texto no está en `extras`, inflar y recorrer el árbol. Pulsar con `performClick()` es [H] |
| Los *Live Updates* promocionados no admiten `customContentView` | [V] [docs][live] | Si Hevy los usa, los campos deberían estar en la notificación estándar |
| Android 15 censura códigos OTP a listeners no fiables | [V] [docs][a15] | No debería afectar a Hevy |
| Apps de fuera de la tienda pueden necesitar "Permitir ajustes restringidos" | [V] [ayuda][rs] | Paso condicional en USER_SETUP |
| ADB queda fuera de la verificación de desarrolladores; despliegue global desde 2027 | [V] [FAQ][dv], leída en resultados de búsqueda | Distribuir APK fuera de ADB (M6) puede exigir registro |

**AccessibilityService** (alternativa secundaria, [H]): lee lo que hay en pantalla, así que exigiría Hevy visible y
el móvil desbloqueado, en contra de RF-010. Se rompe con cada rediseño y da acceso muy amplio. Solo se evalúa si
fallan las PoC 1 y 2.

## 3. Xiaomi Smart Band 10

| Afirmación | Nivel | Fuente |
| --- | --- | --- |
| Está en la tabla oficial de Vela: cápsula, 212×520, 326 ppi | [V] | [multi-screens][ms] |
| Ejecuta quick apps Vela JS (`.rpk`) de terceros | [T] varios | codex-quota-band, MiBand-DevBox |
| `system.interconnect` comunica con una app Android del **mismo paquete y misma firma** | [V] | [interconnect][ic] |
| `vibrator.vibrate` soportado en Band 10; `start` y `stop` **no** | [V] | [vibrator][vib] |
| Al pasar a segundo plano la quick app se detiene, salvo audio, descarga o geolocalización | [V] | [background][bg] |
| Los timers de página no se ejecutan tras destruirla | [V] | [lifecycle][life] |
| `setKeepScreenOn` existe; su soporte en Band 10 no consta en lo leído | [H] | [brightness][bri] |
| La depuración oficial en dispositivo real es solo Watch S4, firmware especial y socios | [V] | [devicedebug][dbg] |
| **No se ha encontrado vía oficial abierta** para instalar un RPK propio en la Band 10 | [V] por lo anterior | Las vías conocidas son de terceros |
| El control de música muestra artista/canción y tiene anterior, siguiente, pausa y volumen | [V], leído en resultados de búsqueda | [FAQ Xiaomi][faq] |
| Ese control funciona con una `MediaSession` nuestra | [H] | Se prueba en el plan B |

### 3.1 SDK Android de Xiaomi (XMS Wearable 1.4)

- [V] Guía 1.4 (PDF enlazado en [interconnect zh][iczh]): `NodeApi`, `AuthApi`, `MessageApi`, `NotifyApi`. El permiso se pide al usuario con `requestPermission`. La guía no menciona registro previo como socio.
- [V] Bytecode del AAR (SHA-256 `9c40fd1c…bc195`): busca `XMS_WEARABLE_SERVICE` primero en `com.mi.health` (Mi Fitness chino) y, si no existe, en `com.xiaomi.wearable` (Mi Fitness global). El script de wrist-navigation exige ese mismo hash al bajarlo del ejemplo oficial.
- [V] No hemos encontrado licencia que permita redistribuir el AAR: no se sube al repositorio.
- [T] codex-quota-band, en una Band 10 real con 小米运动健康 (la app china): el ejemplo oficial sin modificar obtuvo permiso, envió una notificación que vibró, abrió la quick app y envió un mensaje. Las versiones posteriores comunican en ambos sentidos y reconectan, según su informe de aceptación.
- [T] miband-dev (su script usa `com.mi.health`) y wrist-navigation (Band 9 Pro) describen el mismo canal. miband-dev avisa de que al reiniciarse Mi Fitness se pierde el listener en silencio y hay que volver a registrarlo.

### 3.2 Contradicción principal: Mi Fitness global

MiWearBridge afirma que sin autorización de Xiaomi la pulsera no enruta mensajes, y lo evita con LSPosed (root).
Pero su código redirige la librería de **Notify** (`com.mc.xiaomi1`), no el AAR oficial. DevBox exige un Mi Fitness
modificado sin aclarar si es para instalar o para comunicar. Toda la evidencia positiva sin modificaciones que
hemos podido atribuir es de la app china.

> **Conclusión:** con la app china el canal está bien probado por terceros. Con la global (`com.xiaomi.wearable`)
> es **plausible, no demostrado**. Es el riesgo número 1 y se resuelve con el ejemplo oficial de Xiaomi antes de
> programar nada (PoC 4a).

### 3.3 Vías de instalación del RPK

| Vía | Root | Coste o riesgo | Nivel |
| --- | --- | --- | --- |
| **AstroBox-NG** (Android y Windows, AGPL-3.0, parte cerrada, v2.2.6) | No | Pide la cuenta Xiaomi o la clave de la pulsera; rehace el emparejamiento Bluetooth | [T] con Band 10 |
| **Gadgetbridge** (AGPL-3.0, RPK fusionado el 2026-03-23) | No | Necesita la clave y **sustituye** a Mi Fitness mientras se usa | [V] código; [T] Band 9 |
| **Notify for Xiaomi** (cerrada) | No | Intermediaria propia con su propio SDK | [V] según su web; sin probar |
| Mi Fitness modificado o LSPosed | Mod o sí | Incumple las restricciones | Descartada |
| AIoT-IDE en dispositivo real | No | Solo Watch S4 y socios | Inviable |

Riesgo conocido [T]: una quick app de la que no se puede salir deja la pulsera atrapada; se arregla
desinstalándola en la misma sesión de AstroBox (miband-dev, Band 10 Pro).

### 3.4 Regiones y firmware

[H] No hay datos fiables sobre diferencias entre Band 10 global, china y NFC para instalar RPK o usar
`interconnect`. Los proyectos citados no siempre indican variante. Por eso la primera tarea es anotar modelo y firmware.

### 3.5 Datos de los dispositivos del proyecto (2026-11-25)

Móvil leído por ADB, solo consultas de lectura. **[D]** = observado en el dispositivo.

- [D] Android 17 (SDK 37); Hevy 3.2.8; Mi Fitness **global** (`com.xiaomi.wearable`) 3.60.0i. No está instalado `com.mi.health`.
- [D] Mi Fitness global ofrece `com.xiaomi.xms.wearable.WearableXmsService` para `XMS_WEARABLE_SERVICE`: activado, exportado y sin permiso obligatorio. Es el servicio que busca el SDK oficial. **No demuestra** que autorice apps de terceros: eso lo decide la PoC 4a.
- [D] Hevy tiene concedidos `POST_NOTIFICATIONS`, `POST_PROMOTED_NOTIFICATIONS` y `FOREGROUND_SERVICE_SPECIAL_USE`, y un canal de servicio en primer plano y otro de temporizador.
- [D] Cuenta de Hevy gratuita, según su propietario, y notificación de entrenamiento presente.

Notificación real en **modo serie** (Hevy 3.2.8 en español, leída con `dumpsys notification`):

| Campo | Valor | Consecuencia |
| --- | --- | --- |
| Canal | `FOREGROUND_SERVICE_NOTIFICATION_CHANNEL_ID` | Sirve para reconocerla; la PoC 1 también vio avisos independientes en `timer_alarm_channel_id` |
| Estilo | `DecoratedCustomViewStyle` con `contentView` y `bigContentView` | **Se descarta la idea de Live Update con campos estándar** |
| `title`, `text` | `null` | El inspector leyó estos campos en las vistas propias (mapa de la PoC 1) |
| `actions` | Una: "Completar serie", `PendingIntent` de tipo **broadcast** | El envío desde otra app se comprueba en #15. El texto está traducido |
| Cronómetro | `showChronometer=false`, `when` no cambia en 100 s | La PoC 1 localizó el contador en la sección de descanso visible |
| `category` | `workout` | Segunda señal para reconocerla |
| `flags` | en curso, no borrable, servicio en primer plano, `LOCAL_ONLY` | `LOCAL_ONLY` pide no reenviarla a otros dispositivos: no contar con que Mi Fitness la pase |

En **modo descanso** (observado durante algo más de un minuto) es la misma notificación (misma clave, canal y estilo, título y texto vacíos) con otras acciones:

| Posición | Serie | Descanso |
| --- | --- | --- |
| 0 | "Completar serie" | "Omitir" |
| 1 | — | "-15s" |
| 2 | — | "+15s" |

- [D] Todas son `PendingIntent` de tipo broadcast. Son candidatas para RF-006, RF-008 y RF-009. La ejecución desde otra app se prueba en #15.
- [D] **La posición 0 cambia de significado** entre fases. Ejecutar "la acción 0" con un estado viejo haría otra cosa: hay que comprobar la fase justo antes (RNF-014).
- [D] La PoC 1 encontró tres títulos distintos en configuraciones de una sola acción. Distinguir las fases requiere contrastar las acciones y la visibilidad de las vistas.
- [D] No hay cronómetro ni progreso estándar; en varias lecturas aparecía a la vez una segunda copia de la notificación. [H] Hevy la publica de nuevo muy a menudo para mover la cuenta atrás: el listener debe ignorar repeticiones y `rev` no puede subir por cada publicación.
- [D] En serie se observaron ejercicio, serie, peso y repeticiones. En descanso se vieron el ejercicio y su imagen, la siguiente serie, el peso, las repeticiones y la cuenta atrás con barra y tres botones, también con el móvil bloqueado. Completar y omitir funcionaron al pulsar a mano sin desbloquear. El inspector ya leyó ambos árboles en #12. El [mapa de campos y acciones](HEVY_FIELD_MAP.md) detalla los casos reconocibles, los contadores ocultos y los límites. La ejecución desde otra app sigue pendiente de #15. [Observación manual en #2](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/2).
- Lección: un filtro mal hecho sacó la cabecera de una notificación ajena (sin contenido del mensaje y sin guardarla). `dumpsys notification` solo se usa cortando dentro del bloque de `com.hevy`.
- [D] Pulsera (foto de su pantalla "Acerca de"): Xiaomi Smart Band 10, modelo **M2459B1**, HyperOS, versión del SO **3.2.7**. Es la Band 10 normal, no la Pro.
- La caja identifica el modelo M2459B1 sin NFC. Su marcado sugiere distribución internacional. El mercado exacto sigue sin confirmar. El propietario también confirmó que Hevy está en el perfil personal. [Evidencia en #1](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/1).
- [D] El cristal está roto en la parte superior. La interfaz no debe poner botones ahí y en la PoC 3 se prueba el táctil por zonas, para no confundir un fallo del cristal con uno de la app.

## 4. Proyectos revisados

Lista ampliada, herramientas y trucos en [RESOURCES](RESOURCES.md); cómo hacer las apps, en la [guía de desarrollo](../setup/DEVELOPMENT.md).

| Proyecto | Licencia | ¿Útil? | Nota |
| --- | --- | --- | --- |
| [codex-quota-band](https://github.com/Vincent-hechuan/codex-quota-band) | MIT | **Referencia principal** | Band 10, SDK oficial, reconexión, pruebas documentadas |
| [wrist-navigation](https://github.com/Gu-Mie/wrist-navigation) | MIT | **Muy útil** | Mismo patrón: notificación → Android → pulsera (Band 9 Pro) |
| [MiNavigateRing](https://github.com/laizhixingxingdeli/MiNavigateRing) | MIT | Muy útil | Distingue enviado, permitido y confirmado; Band 9 |
| [miband-dev](https://github.com/sohamashodiya/miband-dev) | MIT | Útil | Guía de instalación y medidas 212×520, tomadas en Band 11 y no en la 10 |
| [MiBand-DevBox](https://github.com/Sucharek233/MiBand-DevBox) | GPL-3.0 | Consulta | Probado en Band 10; exige Mi Fitness modificado; su consola Lua puede inutilizar la pulsera |
| [MiWearBridge](https://github.com/batareya16/MiWearBridge) | **Sin licencia** | Consulta | Root y LSPosed. Descartado |
| [Notify XMS](https://www.mibandnotify.com/xiaomi-mi-band/notify-xms-app-instructions.php) | Propietaria | Alternativa | Exige su AAR y su app |
| [padel-band](https://github.com/IlanVivanco/padel-band) | MIT | Útil | Quick app sencilla con pruebas sin dispositivo |
| [AstroBox-NG](https://github.com/AstralSightStudios/AstroBox-NG) | AGPL-3.0 + atribución | Herramienta | Solo instalador |
| [Gadgetbridge](https://codeberg.org/Freeyourgadget/Gadgetbridge) | AGPL-3.0 | Plan C | Envía mensajes móvil→RPK; el sentido contrario no se ve en `XiaomiRpkService` |
| [WatchSDK](https://github.com/A5245/WatchSDK), [Wearable-Debug](https://github.com/A5245/Wearable-Debug) | Sin licencia | Consulta | 2023-2025, Xposed |

El código GPL/AGPL o sin licencia **no se copia** (el proyecto es MIT). El MIT se puede reutilizar conservando su aviso.

[hevy]: https://www.hevyapp.com/features/live-activity/
[nls]: https://developer.android.com/reference/android/service/notification/NotificationListenerService
[act]: https://developer.android.com/reference/android/app/Notification.Action
[live]: https://developer.android.com/develop/ui/views/notifications/live-update
[a15]: https://developer.android.com/about/versions/15/behavior-changes-all
[rs]: https://support.google.com/android/answer/12623953
[dv]: https://developer.android.com/developer-verification/guides/faq
[ms]: https://iot.mi.com/vela/quickapp/en/guide/multi-screens/
[ic]: https://iot.mi.com/vela/quickapp/en/features/network/interconnect.html
[iczh]: https://iot.mi.com/vela/quickapp/zh/features/network/interconnect.html
[vib]: https://iot.mi.com/vela/quickapp/en/features/system/vibrator.html
[bg]: https://iot.mi.com/vela/quickapp/en/guide/framework/other/background-running.html
[life]: https://iot.mi.com/vela/quickapp/en/guide/framework/script/lifecycle.html
[bri]: https://iot.mi.com/vela/quickapp/en/features/system/brightness.html
[dbg]: https://iot.mi.com/vela/quickapp/en/tools/devicedebug/start.html
[faq]: https://www.mi.com/global/support/faq/details/KA-579104/

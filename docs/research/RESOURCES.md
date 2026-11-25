# Recursos: repos, herramientas y trucos

Revisado el 2026-11-25. **[V]** documento oficial o código leído, **[T]** otro proyecto dice haberlo probado, **[H]** hipótesis. La lista complementa [FINDINGS](FINDINGS.md); los pasos están en la [guía de desarrollo](../setup/DEVELOPMENT.md).

"Leído" indica hasta dónde se miró: **código**, **README** o **ficha** (solo descripción y licencia). Estar aquí no significa que funcione ni que sea seguro.

## 1. Repos para copiar ideas

| Repo | Licencia | Leído | Para qué sirve |
| --- | --- | --- | --- |
| [codex-quota-band](https://github.com/Vincent-hechuan/codex-quota-band) | MIT | Código | **La mejor referencia**: Band 10 + SDK oficial, reconexión, caché, pruebas y un experimento con el ejemplo de Xiaomi |
| [wrist-navigation](https://github.com/Gu-Mie/wrist-navigation) | MIT | README y documentos | El patrón más parecido: notificación → Android → pulsera (Band 9 Pro). Servicio, wakelock, descarga verificada del SDK |
| [MiNavigateRing](https://github.com/laizhixingxingdeli/MiNavigateRing) | MIT | README y un documento | Otro con el mismo patrón (Band 9 NFC, firmware 3.1.32, Mi Fitness 3.59.1). Distingue enviado de confirmado; dice ida y vuelta de 0,1 a 0,5 s [T] |
| [miband-hack, Phone Remote](https://github.com/ptrinh/miband-hack/tree/main/demo-apps/phone-remote) | El repo es AGPL-3.0; su README dice MIT para la demo | README | Un mando desde la pulsera, la idea más cercana. **Sus autores no lo han probado en la Band 9 ni en la 10.** No copiar código sin aclarar la licencia |
| [padel-band](https://github.com/IlanVivanco/padel-band) | MIT | Código parcial | App sencilla para Band 10; emulador propio en navegador y pruebas de la página compilada |
| [hermes-skill Band 10](https://github.com/paraflu/hermes-skill-xiaomi-miband10-vela-js) | MIT | Índice y fragmentos | Guía de Vela JS para Band 10: manifest, `interconnect` por etiquetas y fallos comunes. Parte de ella es de terceros: contrastar |
| [miband-dev](https://github.com/sohamashodiya/miband-dev) | MIT | Documentos | Instalación con AstroBox, medidas de 212×520 y salida de la app. Es un plugin de Claude Code |
| [QuickCast](https://github.com/streetartist/QuickCast) | MIT | Fragmentos | Otro emisor Android → Vela con protocolo JSON y firma compartida |
| [BandTOTP-Android](https://github.com/leset0ng/BandTOTP-Android) | MIT | Ficha y README | Cliente Android del SDK (59 estrellas) |
| [klikband](https://github.com/ashafizullah/klikband) | MIT | Guía | Instalación con Gadgetbridge paso a paso (Band 9) |
| [dsband-vela](https://github.com/MCXCC303/dsband-vela) | Sin licencia | Fragmentos | App para Band 10 con canal real y simulado. Solo consulta |
| [band10-toolkit](https://github.com/utsabfdahal/band10-toolkit) | MIT | Ficha | Esferas para Band 10. No hace falta para este proyecto |

## 2. Repos descartados o solo de consulta

| Repo | Por qué |
| --- | --- |
| [MiWearBridge](https://github.com/batareya16/MiWearBridge), [Wearable-Debug](https://github.com/A5245/Wearable-Debug) | Root y LSPosed, sin licencia. Ayudan a entender el enrutado |
| [WatchSDK](https://github.com/A5245/WatchSDK) | Sin licencia, de 2023. Comenta un estado no documentado del móvil |
| [MiBand-DevBox](https://github.com/Sucharek233/MiBand-DevBox) | GPL-3.0, pide Mi Fitness modificado; su consola Lua puede inutilizar la pulsera |
| [MiBand8ProHassControlApps](https://github.com/batareya16/MiBand8ProHassControlApps) | Sin licencia; depende de MiWearBridge |
| [smart-band (Sany18)](https://github.com/Sany18/smart-band) | Sin licencia. Notas sobre el formato RPK |
| [action-relay](https://github.com/GuYanjiao/action-relay) | Sin licencia. Análisis de por qué no hay conexión directa que conserve Mi Fitness (Watch S4) |
| [miband-airmouse](https://github.com/thanhhaiwork1998/miband-airmouse), [freeband](https://github.com/cobanov/freeband), [miwear-sdk](https://github.com/lyxfun-spec/miwear-sdk) | Conexión directa a la pulsera: compite con Mi Fitness. El primero es AGPL-3.0 |
| Parches del APK de Hevy | Incumplen las restricciones |

## 3. Instaladores de RPK

Todos son de terceros. Resumen de riesgos en [ADR-0005](../adr/0005-instalacion-rpk.md).

| Herramienta | Cómo | A tener en cuenta |
| --- | --- | --- |
| [AstroBox-NG](https://github.com/AstralSightStudios/AstroBox-NG) | App Android, Windows, Linux, macOS, iOS. AGPL-3.0, parte cerrada | Cuenta Xiaomi o clave; rehace el emparejamiento. [T] usado en Band 10 |
| [MiBand Hack](https://github.com/ptrinh/miband-hack) | Página web con Web Serial. AGPL-3.0 | Pide la cuenta Xiaomi o la clave en una web. Su README marca la Band 10 como **no probada en dispositivo real**, aunque padel-band la documenta para Band 10 |
| [Gadgetbridge](https://gadgetbridge.org/gadgets/wearables/xiaomi/) | App Android libre | Necesita la clave y sustituye a Mi Fitness mientras se usa |
| [Notify for Xiaomi](https://www.mibandnotify.com/xiaomi-mi-band/notify-xms-app-instructions.php) | App Android cerrada, de pago según padel-band | Usa su propio SDK; no vale el oficial |
| [OronBox](https://github.com/OronCanopy/OronBox) | App Flutter, AGPL-3.0 | Solo se miró la ficha |

## 4. Documentación oficial

| Tema | Enlace |
| --- | --- |
| Vela JS: guía, componentes y APIs | [iot.mi.com/vela/quickapp](https://iot.mi.com/vela/quickapp/en/) |
| `interconnect` (y enlaces al PDF del SDK 1.4 y al ejemplo oficial, versión china) | [Inglés](https://iot.mi.com/vela/quickapp/en/features/network/interconnect.html) · [chino](https://iot.mi.com/vela/quickapp/zh/features/network/interconnect.html) |
| Manifest, ciclo de vida, segundo plano | [Manifest](https://iot.mi.com/vela/quickapp/en/guide/framework/manifest.html) · [ciclo](https://iot.mi.com/vela/quickapp/en/guide/framework/script/lifecycle.html) · [segundo plano](https://iot.mi.com/vela/quickapp/en/guide/framework/other/background-running.html) |
| Vibración, brillo, pantallas | [Vibración](https://iot.mi.com/vela/quickapp/en/features/system/vibrator.html) · [brillo](https://iot.mi.com/vela/quickapp/en/features/system/brightness.html) · [pantallas](https://iot.mi.com/vela/quickapp/en/guide/multi-screens/) |
| aiot-toolkit y depuración real (solo Watch S4) | [Toolkit](https://iot.mi.com/vela/quickapp/en/tools/toolkit/start.html) · [depuración](https://iot.mi.com/vela/quickapp/en/tools/devicedebug/start.html) |
| Android: notificaciones | [NotificationListenerService](https://developer.android.com/reference/android/service/notification/NotificationListenerService) · [Notification.Action](https://developer.android.com/reference/android/app/Notification.Action) · [RemoteViews](https://developer.android.com/reference/android/widget/RemoteViews) |
| Android: segundo plano y verificación de desarrolladores | [Inicio en segundo plano](https://developer.android.com/guide/components/activities/background-starts) · [verificación](https://developer.android.com/developer-verification/guides/faq) |
| Hevy Live Activity | [hevyapp.com](https://www.hevyapp.com/features/live-activity/) |
| Band 10: preguntas frecuentes | [mi.com](https://www.mi.com/global/support/faq/details/KA-579104/) |
| Subagentes de Claude Code | [Documentación](https://code.claude.com/docs/en/sub-agents.md) |

## 5. Trucos y avisos útiles

**Pulsera**

- [T] Compilar con `--enable-jsc`: padel-band y MiBand Hack avisan de que la Band 10 se bloquea con JavaScript sin compilar.
- [T] `deviceTypeList` debe ser `watch`; con `band` la instalación falla (hermes-skill).
- [T] hermes-skill pide `simulationVersion: "default"`; codex-quota-band lo lleva y padel-band no. `minPlatformVersion`: 1000, 1100 o 1200 según el proyecto. Sin decidir.
- [T] Cambiar el `package` impide actualizar: queda como otra app. Subir `versionCode` en cada versión.
- [T] Hay que probar que se puede salir antes de cerrar el instalador; si no, desinstalar en la misma sesión.
- [T] Reinstalar no cierra la copia abierta: cerrarla y abrirla.

**Canal**

- [V] Mismo paquete y misma firma en APK y RPK.
- [T] El permiso se pide una vez por app y pulsera, y lo guarda Mi Fitness (action-relay, Watch S4).
- [T] Tres ajustes contra cortes en Mi Fitness y nuestra app: batería sin restricciones, autoinicio y bloqueo en recientes.
- [T] Un reinicio de Mi Fitness deja el listener mudo; volver a registrarlo.
- [T] La pulsera atiende a una sola app acompañante a la vez: conectar otra corta Mi Fitness (action-relay, klikband).

**Hevy y Android**

- Todo lo visto en el móvil está en [FINDINGS §3.5](FINDINGS.md).
- La acción 0 cambia de significado entre serie y descanso.
- `LOCAL_ONLY`: no contar con que la notificación de Hevy llegue sola a la pulsera.
- ADB para leer solo Hevy: cortar dentro del bloque de `com.hevy`, nunca volcar todas las notificaciones.

```sh
adb shell "dumpsys notification --noredact | sed -n '/^    NotificationRecord(.*pkg=com\.hevy /,/^      publicNotification=/p'"
```

Antes de compartir esa salida, revísala: puede contener datos personales.

## 6. Preguntas abiertas

1. ¿Qué textos hay en las vistas de Hevy? (#9, #12)
2. ¿Pulsa bien otra app sus botones, también con el móvil bloqueado? (#14, #15)
3. ¿Acepta Mi Fitness global una app propia? (#22)
4. ¿Se instala y se puede cerrar un RPK propio en SO 3.2.7? (#21)
5. ¿Qué hace la app con la pantalla apagada? (#20, #21)
6. ¿Vale el plan B con el control de música? (#3, #28)

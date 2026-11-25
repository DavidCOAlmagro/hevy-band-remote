# Guía para la persona que hace las pruebas

Haz solo lo de tu fase. Los nombres de menú cambian según el fabricante: si no encuentras uno, usa el buscador de Ajustes.
Las rutas de Hevy y Mi Fitness no se han comprobado en tu móvil todavía.

## 1. Acciones obligatorias ahora (M0)

Nada de esto instala apps en la pulsera ni la desvincula.

### 1.1 Anota versiones

| Dato | Dónde |
| --- | --- |
| Modelo de pulsera (normal, NFC, Pro, Ceramic…) y firmware | Mi Fitness → Dispositivo → tu pulsera → información o actualización. También en la caja |
| Región | En la caja: global, europea o china |
| Versión de Android y del sistema del móvil | Ajustes → Información del teléfono |
| Versión de Hevy | Ajustes → Apps → Hevy → abajo del todo |
| Versión de Mi Fitness | Ajustes → Apps → Mi Fitness → abajo del todo |

**No actualices nada todavía** y no compartas número de serie, MAC ni cuenta.

### 1.2 Activa la depuración USB

1. Ajustes → Información del teléfono → toca 7 veces "Número de compilación".
2. Ajustes → Sistema → Opciones para desarrolladores → activa **Depuración USB**.
3. Conecta el cable y acepta la huella del ordenador en el móvil.

Desactívala cuando acabes cada sesión de pruebas.

### 1.3 Comprueba ADB y saca los datos que faltan

ADB es un programa del ordenador que habla con el móvil por cable (paquete `Google.PlatformTools` de winget). Comprueba la conexión:

```powershell
adb devices
```

Qué Mi Fitness tienes (`com.xiaomi.wearable` es el global, `com.mi.health` el chino):

```powershell
adb shell pm list packages | Select-String "com.xiaomi.wearable|com.mi.health|com.hevy"
```

Si el Mi Fitness global ofrece el servicio que necesitamos (sale una línea si lo tiene):

```powershell
adb shell dumpsys package com.xiaomi.wearable | Select-String "XMS_WEARABLE_SERVICE"
```

Si tienes el chino:

```powershell
adb shell dumpsys package com.mi.health | Select-String "XMS_WEARABLE_SERVICE"
```

Que aparezca la línea es buena señal, no la prueba definitiva: esa es la PoC 4a.

### 1.4 Activa Live Activity de Hevy y mírala

1. Ajustes → Apps → Hevy → Notificaciones: activa pantalla de bloqueo y emergentes.
2. En Hevy busca "Live Activity" en los ajustes y actívala si existe.
3. Empieza un **entrenamiento vacío de prueba** con un ejercicio y 3 series.
4. Baja la cortina y expande la notificación: anota qué texto y qué botones ves.
5. Bloquea el móvil: ¿siguen los botones? Completa una serie desde ahí: ¿pide desbloquear?
6. Descarta el entrenamiento al acabar para no ensuciar tu historial.

Esto adelanta media PoC 1 sin instalar nada.

### 1.5 Mira el control de música (plan B)

Reproduce música en el móvil y abre Música en la pulsera: ¿salen título y artista?, ¿van anterior, siguiente y pausa?, ¿y con el móvil bloqueado?

## 2. Acciones opcionales

- **Quitar restricción de batería** a Mi Fitness: Ajustes → Apps → Mi Fitness → Batería → Sin restricciones. Se puede revertir.
- **Instalar el entorno Android** (Android Studio) solo si vas a compilar en tu PC.
- **Emulador Vela** (AIoT-IDE): sirve para ver la interfaz sin pulsera.

## 3. Acciones pendientes de validación

No las hagas hasta que su issue `human-required` diga que toca.

### 3.1 Instalar un APK de desarrollo (PoC 1, 2 y 4)

```powershell
adb install -r ruta\al\archivo.apk
```

Después: Ajustes → Apps → Acceso especial → **Acceso a notificaciones** → activa la app. Si Android lo bloquea: Ajustes → Apps → la app → menú ⋮ → **Permitir ajustes restringidos**. Hazlo solo con nuestro APK.

La app puede pedir permiso de notificaciones y, si hace falta, "Dispositivos cercanos" (Bluetooth). Hoy **no está demostrado** que lo necesite: el SDK habla con Mi Fitness, no con la pulsera.

### 3.2 Ejemplo oficial de Xiaomi (PoC 4a)

Usa el APK y el RPK del ejemplo oficial enlazado en la [documentación de interconnect](https://iot.mi.com/vela/quickapp/zh/features/network/interconnect.html). Necesita instalar el RPK, así que va después de decidir el apartado 3.3.

### 3.3 Instalar una app de prueba en la pulsera (PoC 3)

Decide antes el [ADR-0005](../adr/0005-instalacion-rpk.md). Si eliges AstroBox:

1. Bájalo solo de [sus releases oficiales](https://github.com/AstralSightStudios/AstroBox-NG/releases).
2. Pon a la cuenta Xiaomi una contraseña que no uses en otro sitio y verificación en dos pasos.
3. Sincroniza Mi Fitness antes, por si hubiera que emparejar de nuevo.
4. Conecta tú y acepta tú los avisos de emparejamiento. **No cierres nada mientras conecta.**
5. Instala el `.rpk`, ábrelo en la pulsera y **comprueba que puedes salir** antes de cerrar AstroBox. Si no puedes, desinstálalo desde AstroBox en esa misma sesión.
6. Cierra AstroBox, abre Mi Fitness y comprueba que la pulsera vuelve a conectar y que llegan notificaciones.

### 3.4 Sacar logs

Borra los anteriores:

```powershell
adb logcat -c
```

Haz la prueba y guarda solo los de nuestra app (cambia el nombre de paquete si la issue dice otro):

```powershell
adb logcat -d --pid=$(adb shell pidof io.github.davidcoalmagro.hevybandremote) > captura.txt
```

Para la PoC 1 usa mejor el botón Exportar de la app: ya viene filtrado a Hevy.

### 3.5 Hacer las pruebas y enviar resultados

1. Sigue la ficha de [pruebas físicas](../testing/PHYSICAL_TESTS.md).
2. Abre el archivo y borra nombres, notas, número de serie, MAC o cuenta.
3. Pega la ficha y el resultado como comentario en la issue. Los volcados no se suben a git.
4. Quita la etiqueta `blocked` de la siguiente issue solo si la prueba ha pasado.

## 4. Acciones que NO debes hacer todavía

- Desvincular o restablecer la pulsera.
- Actualizar o cambiar firmware, o instalar firmware especial.
- Cambiar al Mi Fitness chino o instalar uno modificado.
- Root, desbloquear el bootloader, LSPosed o Magisk.
- Usar Gadgetbridge o Notify con la pulsera.
- Extraer o compartir la clave de la pulsera.
- Dar permiso de **accesibilidad** a nuestra app.
- Instalar versiones modificadas de Hevy.

## 5. Deshacerlo todo

1. Ajustes → Acceso a notificaciones → desactiva la app.
2. Desinstala la app de prueba:

```powershell
adb uninstall io.github.davidcoalmagro.hevybandremote
```

3. Pulsera: desinstala el RPK desde la herramienta con la que lo instalaste.
4. Cierra sesión en AstroBox, desinstálalo y cambia la contraseña de Xiaomi si la usaste allí.
5. Mi Fitness: retira el permiso de la app de terceros si aparece.
6. Revoca autorizaciones de depuración USB y desactívala.

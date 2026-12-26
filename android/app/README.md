# Pantalla de capturas de Hevy

Al abrir **Hevy Remote**, la pantalla muestra el estado del acceso a
notificaciones. **Abrir ajustes de notificaciones** lleva al ajuste del
sistema. El historial muestra la fecha, la hora local y el tipo de cada
evento, del más reciente al más antiguo. Se actualiza al volver a la
pantalla o al pulsar **Actualizar historial**.

**Exportar JSON** abre el selector de documentos de Android. Al elegir un
destino, la app escribe una instantánea del buffer en ese archivo como JSON
UTF-8. Revisa el archivo y retira datos personales antes de compartirlo,
según la [guía de instalación y pruebas](../../docs/setup/USER_SETUP.md#35-hacer-las-pruebas-y-enviar-resultados).

**Borrar todas las capturas** pide confirmación y vacía el historial de la
app. Las copias que ya se exportaron se eliminan desde donde se guardaron.
El listener y la pantalla usan el mismo buffer de hasta 32 eventos. El
historial se pierde cuando termina el proceso de la app.

## Acciones manuales de Hevy

Con una notificación de entrenamiento reconocible, **Acciones de Hevy**
habilita **Completar serie** durante una serie, o **Omitir descanso**,
**Reducir descanso 15 s** y **Ampliar descanso 15 s** durante un descanso.
Cada botón abre una confirmación con el ejercicio y la serie a los que se
aplicará la acción.

Marca **Enviar tras 10 segundos** antes de abrir el diálogo para disponer
de diez segundos, a partir de la confirmación, para bloquear el móvil.
Android puede aplazar el callback si el proceso se suspende. Se descarta
si llega más de tres segundos tarde o si ya cambió el contexto confirmado.
La prueba física corresponde a [#15](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/15).

Debajo de los botones se ven los últimos ocho resultados de la sesión de la
app. Tras el envío, la pantalla indica si se observó un cambio compatible,
cuánto tardó o si el resultado quedó sin confirmar. Los descartes y las
cancelaciones se muestran en esa misma lista. Este historial se conserva en
memoria y queda fuera del JSON de capturas.

## Integración simulada con la pulsera

`SimulatedPhoneCoordinator` intercambia bytes JSON v1 mediante un envío inyectado
y usa el códec y el control de comandos de `core`. Cada `hello` abre una sesión nueva.
La fuente proporciona un ejercicio sintético, su serie actual y el total.

El coordinador acepta solo `complete_set`, emite el ACK `accepted` antes de
entregar el comando al ejecutor simulado y confirma si recibe la observación
correlacionada de la siguiente serie dentro de los tres segundos. En la última
serie espera el fin del entrenamiento sintético. Una observación sin su
comando puede actualizar la instantánea. Los callbacks se invocan en un
único bucle de eventos. La simulación llama a `expire()` al alcanzar el
plazo y puede recoger tiempos monotónicos en memoria con `record`.

La prueba JVM `SimulatedPhoneCoordinatorTest` cubre el intercambio de bytes,
la reconexión, los duplicados, el rechazo de estados antiguos y los resultados
del ejecutor y de la observación. Se ejecuta desde `android/` con
`./gradlew :app:testDebugUnitTest`. La conexión y las acciones reales en la
pulsera siguen pendientes en [#33](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/33).

## Verificación automatizada

Desde `android/`, ejecuta `./gradlew test assembleDebug`.
`CaptureExportTest` usa el mismo escritor que recibe el destino del
selector. Escribe un JSON sintético con un carácter acentuado en un archivo
temporal y compara el archivo byte a byte con el JSON original en UTF-8.
`NotificationCaptureTest` registra dos eventos sintéticos y comprueba que,
tras borrarlos, la instantánea es `[]`. También comprueba que el listener
sigue clasificando los cambios de una notificación activa.

## Pantalla de estado

`StatusActivity` es ahora la pantalla de inicio. Lista lo que falta para funcionar (acceso a
notificaciones, Hevy, Notify, pulsera, app de la pulsera y entrenamiento) con un texto por
estado y, cuando hay arreglo, un botón al ajuste o a la tienda. Las herramientas de captura de las
pruebas están en un botón al final. La lógica es `setup/SetupChecklist`, que se prueba con
entradas inventadas (`SetupChecklistTest`, con Robolectric, ya usado en `hevy-source`). El
manifiesto declara `<queries>` para saber si Hevy y Notify están instaladas, para que Android deje ver
quién creó los botones del aviso de Hevy y para que la compilación privada encuentre a Notify. Un
estado de la pulsera «no incluye el canal» es normal en este repositorio:
ver [band-link](../band-link/README.md).

Estas pruebas se ejecutan en JVM. La interacción con el selector del
sistema queda pendiente de verificación en Android.

[Selector de documentos de Android](https://developer.android.com/training/data-storage/shared/documents-files#create-file)

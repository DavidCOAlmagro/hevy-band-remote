<p align="center">
  <img src="docs/images/portada.png" alt="Tres pantallas de la pulsera: la serie, la confirmación y el descanso" width="860">
</p>

<p align="center">
  <a href="https://github.com/DavidCOAlmagro/hevy-band-remote/actions/workflows/android.yml"><img src="https://github.com/DavidCOAlmagro/hevy-band-remote/actions/workflows/android.yml/badge.svg?branch=main" alt="Estado de Android"></a>
  <a href="https://github.com/DavidCOAlmagro/hevy-band-remote/actions/workflows/wearable.yml"><img src="https://github.com/DavidCOAlmagro/hevy-band-remote/actions/workflows/wearable.yml/badge.svg?branch=main" alt="Estado de la pulsera"></a>
  <a href="https://github.com/DavidCOAlmagro/hevy-band-remote/actions/workflows/demo.yml"><img src="https://github.com/DavidCOAlmagro/hevy-band-remote/actions/workflows/demo.yml/badge.svg?branch=main" alt="Estado de la demo"></a>
  <a href="LICENSE"><img src="https://img.shields.io/badge/licencia-MIT-4be08a" alt="Licencia MIT"></a>
</p>

Un mando para los entrenamientos de [Hevy](https://www.hevyapp.com/) en una **Xiaomi Smart Band 10**. Ves el ejercicio, la serie y el descanso en la muñeca, y completas series sin sacar el móvil del bolsillo.

<h3 align="center">
  <a href="https://davidcoalmagro.github.io/hevy-band-remote/">▶ Probar la demo</a>
  &nbsp;·&nbsp;
  <a href="https://github.com/DavidCOAlmagro/hevy-band-remote/releases/latest/download/hevy-band-remote-demo.html">⬇ Descargarla</a>
</h3>

<p align="center">
  No necesitas ni pulsera ni móvil. La descarga es un solo archivo que se abre con doble clic en el navegador.
</p>

<p align="center">
  <img src="docs/images/demo.gif" alt="Se completa una serie desde la pulsera, el móvil lo refleja y empieza el descanso" width="700">
</p>

> **In English.** This is a remote control for [Hevy](https://www.hevyapp.com/) workouts that runs on a Xiaomi Smart Band 10. An Android app reads Hevy's workout notification and presses its buttons when you tap the band. The demo runs the band's own screen code in your browser, with a simulated phone. The interface and the documentation are in Spanish.

## Qué hace

- **Completa series** desde la muñeca, con una confirmación para evitar toques sin querer.
- **Controla el descanso**: cuenta atrás, −15 s, +15 s y omitir.
- **No inventa resultados**: solo dice «Hecho» cuando ha visto el cambio en Hevy. Si no lo ve, dice «Sin confirmar».
- **Se reconecta sola** si se corta el enlace con el móvil.
- **Respeta tu privacidad**: la app no pide permiso de Internet, no necesita root y no modifica Hevy.

## Cómo funciona

```mermaid
flowchart LR
  H["Hevy<br/>aviso del entrenamiento"] <-->|lee y pulsa sus botones| A["App Android<br/>Kotlin"]
  A <-->|mensajes JSON| N["Notify for Xiaomi"]
  N <-->|Bluetooth| B["App de la pulsera<br/>JavaScript, Vela"]
```

Hevy muestra un aviso con botones mientras entrenas. La app Android lo lee y manda a la pulsera lo que hay en pantalla. Cuando tocas un botón en la muñeca, la app pulsa el botón equivalente del aviso.

Lo difícil es no marcar nunca una serie que no toca. Cada toque lleva la versión de la pantalla que estabas viendo, y el móvil lo rechaza si ya ha cambiado. Tampoco se aceptan órdenes repetidas ni dos a la vez. Todo está descrito en el [protocolo](protocol/README.md).

## La app del móvil

Dice de un vistazo si está todo listo y, si falta algo, lleva al ajuste que lo arregla.

<p align="center">
  <img src="docs/images/app-lista.png" alt="App del móvil con todo listo" width="260">
  &nbsp;&nbsp;
  <img src="docs/images/app-falta.png" alt="App del móvil cuando faltan permisos y aplicaciones" width="260">
</p>

## Estado

| | |
| --- | --- |
| ✅ | Completar series y controlar el descanso en una Smart Band 10 real, con Hevy 3.6.2 en español |
| ✅ | Más de 200 pruebas automáticas entre Android, la pulsera y la demo |
| ✅ | [Revisión de seguridad](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/43) del código y de los permisos |
| ⏳ | [Entrenamiento completo de una hora](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/44) |
| ❌ | Cambiar peso y repeticiones: el aviso de Hevy [no tiene botones para eso](https://github.com/DavidCOAlmagro/hevy-band-remote/issues/49) |

## Usarla con tu pulsera

No hay una app lista para instalar. El enlace con la pulsera usa una biblioteca de Notify que no se puede redistribuir, así que cada persona tiene que compilar su copia con [esta guía](poc/notify-hevy/COMPILAR.md). Solo está probada con la Smart Band 10, y conviene leer antes los [riesgos de instalar apps en la pulsera](docs/adr/0005-instalacion-rpk.md).

## El código

| Carpeta | Contenido |
| --- | --- |
| [`android/`](android/README.md) | App del móvil, en Kotlin |
| [`wearable/`](wearable/README.md) | App de la pulsera, en JavaScript para Vela |
| [`protocol/`](protocol/README.md) | Mensajes entre las dos: esquema y ejemplos |
| `demo/` | La demo del navegador, que usa la pantalla real de `wearable/` |
| [`docs/`](docs/architecture/ARCHITECTURE.md) | Arquitectura, [decisiones](docs/adr/README.md), [requisitos](docs/requirements/REQUIREMENTS.md) e [investigación](docs/research/FINDINGS.md) |
| `poc/` | Pruebas de concepto con las que se eligió cada vía |

Para generar la demo en tu equipo solo hace falta Python. Queda en `demo/dist/index.html`:

```sh
python demo/build.py
```

Cada módulo explica en su README cómo pasar sus pruebas. Si quieres colaborar, empieza por [CONTRIBUTING.md](CONTRIBUTING.md).

## Aviso

Proyecto personal e independiente, sin relación con Hevy ni con Xiaomi, que son marcas de sus dueños. El código propio tiene licencia [MIT](LICENSE). Las bibliotecas de Xiaomi y de Notify son propietarias y no se distribuyen aquí.

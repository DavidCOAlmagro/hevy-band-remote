# hevy-band-remote

Mando local para los entrenamientos de [Hevy](https://www.hevyapp.com/) desde una **Xiaomi Smart Band 10**: ver ejercicio, serie y descanso, y completar series sin sacar el móvil del bolsillo.

> **Estado: investigación (M0).** Todavía **no hay aplicación**. Solo se ha leído información del móvil y de la pulsera; no se ha instalado ni ejecutado nada en ellos.

## Qué quiere conseguir

- Completar una serie, omitir el descanso y sumar o restar 15 s desde la muñeca, también con el móvil bloqueado.
- Ver ejercicio, serie, peso, repeticiones y descanso restante.
- Sin Hevy Pro, sin root, sin modificar Hevy ni Mi Fitness, sin servidores y sin permiso de Internet.

## Cómo funcionará (provisional)

```mermaid
flowchart LR
  H["Hevy<br/>notificación del entrenamiento"] <--> A["App Android propia<br/>lee y pulsa sus botones"]
  A <-- "SDK oficial de Xiaomi" --> M["Mi Fitness"]
  M <-- Bluetooth --> B["App propia en la Band 10"]
```

1. Hevy publica una notificación mientras entrenas, con botones.
2. Nuestra app Android la lee (`NotificationListenerService`) y puede pulsar esos botones.
3. Se comunica con una app propia en la pulsera a través de Mi Fitness.

**Plan B**, si Mi Fitness no acepta apps de terceros: usar el control de música de la pulsera, sin instalar nada en ella.

## Qué se sabe ya

| Pregunta | Respuesta | Estado |
| --- | --- | --- |
| ¿Live Activity es gratis? | Sí, según Hevy | Documentado |
| ¿Hay botones que otra app pueda pulsar? | Serie: "Completar serie". Descanso: "Omitir", "-15s", "+15s". Todos sin abrir pantalla | Visto en el móvil, sin ejecutar |
| ¿Se pueden leer ejercicio, peso y descanso? | Título y texto vienen vacíos; habría que leer las vistas propias de Hevy | **Por probar** (#9, #12) |
| ¿Funciona bloqueado? | No se sabe | **Por probar** (#15) |
| ¿Mi Fitness global acepta nuestra app? | El servicio existe y es accesible | **Por probar** (#22) |
| ¿Se puede instalar una app en la Band 10? | Sí según otros proyectos, con instaladores de terceros | **Por probar** (#21) |
| ¿Editar peso y reps desde la pulsera? | Hevy dice que se hace en la app | Bloqueado (#49) |

Detalle en [viabilidad](docs/research/FEASIBILITY.md) e [investigación](docs/research/FINDINGS.md).

## Dispositivos de referencia

| | Versión |
| --- | --- |
| Pulsera | Xiaomi Smart Band 10 (M2459B1), SO 3.2.7, 212×520 |
| Móvil | Android 17, sin root |
| Hevy | 3.2.8, cuenta gratuita |
| Mi Fitness | Global (`com.xiaomi.wearable`) 3.60.0i |

Nada garantiza que otras versiones se comporten igual.

## Documentación

| Quiero… | Documento |
| --- | --- |
| Entender el diseño | [Arquitectura](docs/architecture/ARCHITECTURE.md), [ADR](docs/adr/README.md), [protocolo](protocol/README.md) |
| Saber cómo hacer las apps | [Guía de desarrollo](docs/setup/DEVELOPMENT.md) |
| Ver repos, herramientas y trucos | [Recursos](docs/research/RESOURCES.md) |
| Ver de dónde sale cada dato | [Investigación](docs/research/FINDINGS.md) |
| Ver qué se exige | [Requisitos](docs/requirements/REQUIREMENTS.md) |
| Probar con móvil y pulsera | [USER_SETUP](docs/setup/USER_SETUP.md) y [pruebas físicas](docs/testing/PHYSICAL_TESTS.md) |
| Saber el orden de trabajo | [Plan](docs/architecture/PLAN.md); el estado vive en las issues |
| Trabajar como agente | [AGENTS.md](AGENTS.md) y [prompt para una issue](docs/setup/AGENT_PROMPT.md) |

## Estructura

```text
android/    app Android (vacío hasta la issue #7)
wearable/   app de la pulsera (vacío hasta la issue #18)
protocol/   mensajes entre ambas: esquema y ejemplos
tools/      comprobaciones del repositorio
tests/      pruebas que cruzan módulos
docs/       investigación, arquitectura, requisitos, guías y ADR
```

## Comprobar el repositorio

```sh
python tools/check_repo.py
pip install jsonschema
python tools/check_protocol.py
```

## Hoja de ruta

| Milestone | Qué demuestra |
| --- | --- |
| M0 | Versiones conocidas y vía de instalación decidida |
| M1 | PoC 1 y 2: leer Hevy y ejecutar sus acciones |
| M2 | PoC 3 y 4a: app propia en la pulsera y canal oficial |
| M3 | PoC 4: mensajes en ambos sentidos |
| M4 | PoC 5 y MVP |
| M5 | Batería, latencia y estabilidad |
| M6 | Vibración, idiomas, otros modelos y publicación |

El MVP **no empieza** hasta que las pruebas de concepto pasen.

## Aviso

Proyecto independiente, sin relación con Hevy ni con Xiaomi. Instalar apps de terceros en la pulsera tiene riesgos: lee antes el [ADR-0005](docs/adr/0005-instalacion-rpk.md). Código propio bajo [MIT](LICENSE); el SDK de Xiaomi es propietario y no se distribuye aquí.

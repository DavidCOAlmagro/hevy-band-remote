# Arquitectura (provisional)

Válida solo si pasan las puertas G1 y G2. Decisiones en [ADR](../adr/README.md); mensajes en [protocolo](../../protocol/README.md).

```mermaid
flowchart LR
  subgraph Movil["Móvil Android (sin root)"]
    H["Hevy sin modificar<br/>fuente de verdad"]
    subgraph App["hevy-band-remote (sin permiso INTERNET)"]
      HS["hevy-source<br/>NotificationListener"] --> C["core<br/>estado y comandos"]
      C --> AX["hevy-source<br/>ejecutor PendingIntent"]
      C <--> BL["band-link<br/>canal intercambiable"]
    end
    MF["Mi Fitness sin modificar"]
    H -- notificación --> HS
    AX -- acción --> H
    BL <-- "SDK XMS" --> MF
  end
  MF <-- Bluetooth --> W["Quick app Vela<br/>Band 10, 212×520"]
```

## Módulos

| Módulo | Responsabilidad | No hace |
| --- | --- | --- |
| `android/core` | Kotlin puro: estado, máquina de estados, duplicados, caducidad | No conoce Android, Hevy ni Xiaomi |
| `android/hevy-source` | Notificación → estado; ejecutar una acción concreta | No decide si un comando es válido |
| `android/band-link` | Interfaz `BandLink` e implementaciones (XMS, MediaSession, simulada) | No interpreta entrenamientos |
| `android/app` | Permisos, pantalla de estado, unión de módulos | Sin lógica de negocio |
| `wearable` | Mostrar estado, cuenta atrás local, enviar comandos | No inventa estado ni reintenta completar |
| `protocol` | Esquema y ejemplos que comparten ambos lados | Sin lógica |

`BandLink` y `HevySource` son las dos costuras: permiten trabajar con simulaciones y pasar al plan B sin tocar `core`.

## Completar una serie

```mermaid
sequenceDiagram
  participant W as Pulsera
  participant P as Android
  participant H as Hevy
  P->>W: state (sid, rev=41)
  W->>P: cmd complete_set (id=w-7, sid, rev=41)
  Note over W: botón desactivado, un comando en vuelo
  alt sid o rev antiguos
    P->>W: ack rejected (stale) y state nuevo
  else válido
    P->>W: ack accepted
    P->>H: PendingIntent.send()
    H-->>P: notificación actualizada
    alt cambia como se esperaba en 3 s
      P->>W: state (rev=42) y ack confirmed
    else no cambia
      P->>W: ack unconfirmed, sin reintento
    end
  end
```

## Estados de la app Android

```mermaid
stateDiagram-v2
  [*] --> SinPermiso
  SinPermiso --> Esperando: acceso a notificaciones
  Esperando --> Activo: notificación reconocida
  Esperando --> FormatoDesconocido: no reconocida
  Activo --> Descanso: temporizador
  Descanso --> Activo
  Activo --> Esperando: notificación retirada
  Descanso --> Esperando: notificación retirada
  Activo --> FormatoDesconocido
  FormatoDesconocido --> Esperando
```

En `FormatoDesconocido` no se acepta ningún comando. La conexión con la pulsera es independiente de este estado.

## Puertas

- **G0** (cierra M0): versiones conocidas y vía de instalación decidida.
- **G1** (cierra M1): qué campos y acciones de Hevy existen, también con el móvil bloqueado.
- **G2** (cierra M3): canal elegido (A, B o C) con mensajes en ambos sentidos.
- **G3** (abre el MVP): PoC 5 superada. Hasta entonces **no se desarrolla el MVP integrado**.

## Pendiente de decidir

Instalación del RPK (ADR-0005), canal definitivo (ADR-0002), `minSdk` e identidad (ADR-0006 y 0008) y si la pulsera mantiene la pantalla encendida.

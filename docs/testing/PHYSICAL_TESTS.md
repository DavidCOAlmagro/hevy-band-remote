# Pruebas físicas

Cada prueba la hace una persona. Copia la ficha en la issue correspondiente. Cada resultado es `pasa`, `falla` o `no probado`: nunca se deduce.

## Ficha

```text
Prueba:
Fecha:
Versiones: Android / Hevy / Mi Fitness (paquete) / firmware
Móvil: bloqueado | desbloqueado
Resultado de cada paso:
Observaciones:
```

## PoC 1: inspector de notificaciones

1. Sin entrenamiento: no aparece ninguna captura.
2. Empezar entrenamiento: aparece una captura de `com.hevy`.
3. Completar serie en Hevy, cambiar de ejercicio, empezar y acabar descanso: una captura por cambio.
4. Repetir con un ejercicio con peso, otro por tiempo y otro de peso corporal.
5. Recibir un mensaje de otra app: **no** se registra.
6. Exportar, revisar y borrar.

## PoC 2: ejecutor de acciones

Con entrenamiento de prueba y confirmación en pantalla antes de cada acción.

| Acción | Desbloqueado | Bloqueado | Bloqueado 10 min |
| --- | --- | --- | --- |
| Completar serie | | | |
| Saltar descanso | | | |
| Más descanso | | | |
| Menos descanso | | | |

Anota si Hevy cambió, cuánto tardó y si se abrió alguna pantalla. Pulsa dos veces seguidas completar y anota cuántas series se completan.

## PoC 3: Hello World en la pulsera

1. Instala, abre, se ve entero en la cápsula.
2. **Sale con el gesto atrás** (antes de cerrar el instalador).
3. Mi Fitness reconecta y llegan notificaciones.
4. Sonda: toca arriba, centro y abajo (¿responde cada zona?); vibra; ¿sigue el contador con pantalla apagada, 1 min fuera y al volver?; ¿funciona mantener pantalla?
5. Desinstala sin problemas.

## PoC 4a: ejemplo oficial de Xiaomi

Con Mi Fitness sin modificar. Anota el texto exacto de cada resultado: nodo encontrado, permiso, `sendNotify` (¿vibra?), abrir app, mensaje móvil→pulsera (¿se ve?), mensaje pulsera→móvil (¿se ve?).

## PoC 4: comunicación

1. 50 idas y vueltas: mediana, p95 y perdidos.
2. Móvil bloqueado 10 min y repetir.
3. Apagar y encender Bluetooth: segundos hasta reconectar, 5 veces.
4. Cerrar Mi Fitness a la fuerza y abrirlo: ¿vuelve sin abrir nuestra app?
5. Cerrar y abrir la app de la pulsera.

## PoC 5: integración mínima

1. El ejercicio real aparece en la pulsera.
2. Completar una serie desde la pulsera, con confirmación: se completa **exactamente una**.
3. Cambiar de serie en Hevy y pulsar con la pantalla vieja: se rechaza.

## MVP

Entrenamiento real de 60 min con el móvil bloqueado en el bolsillo. Recorre RF-001 a RF-014 y anota batería al empezar y al acabar.

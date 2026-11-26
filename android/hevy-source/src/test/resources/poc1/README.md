# Casos sintéticos de la PoC 1

Cada JSON representa **un evento independiente**. Los ocho objetos se escribieron desde cero a partir del [mapa de campos](../../../../../../docs/research/HEVY_FIELD_MAP.md). Los nombres de ejercicio, índices, cargas, repeticiones y tiempos son inventados. Los títulos de acción, IDs de recursos, tipos y patrones en español reproducen la interfaz observada en Hevy 3.2.8.

Son proyecciones del JSON del inspector. Conservan los nombres y el anidamiento de los campos que se comparan, los antecesores de cada texto y su visibilidad. Se omiten extras, marcas de tiempo, imágenes, barras y otras propiedades ajenas al caso. Un campo omitido queda fuera de la proyección. El valor `null` sí representa una ausencia observada.

| Fixture | Qué debe distinguir el lector |
| --- | --- |
| [weighted-set](weighted-set.json) | Serie con peso y reps. Ignorar el texto de descanso en una sección oculta. |
| [weighted-rest](weighted-rest.json) | La sección estática compacta está oculta. La vista expandida muestra la siguiente serie y el contador visible. |
| [timed-set](timed-set.json) | Duración prevista sin peso ni reps. |
| [bodyweight-set](bodyweight-set.json) | Reps sin peso. |
| [no-values](no-values.json) | Índices de serie sin valores previstos. La única acción abre la app. |
| [add-exercise](add-exercise.json) | Encabezado de interfaz, serie oculta y acción de añadir un ejercicio. |
| [workout-published](workout-published.json) | Publicación del canal de entrenamiento sin vistas ni acciones disponibles. |
| [alarm-removed](alarm-removed.json) | Retirada del canal de temporizador sin vistas ni acciones. No acredita el fin del entrenamiento. |

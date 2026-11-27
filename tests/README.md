# tests

Pruebas que cruzan módulos (contrato Android ↔ pulsera con los ejemplos de [protocol](../protocol/README.md)). Las pruebas unitarias viven en cada módulo.

## Ejecución local

Requiere JDK 17 y Node.js 24. Desde la raíz del repositorio:

```sh
(cd android && ./gradlew :core:test)
node --test wearable/test/protocol-wire.test.mjs
```

El workflow [`contract.yml`](../.github/workflows/contract.yml) ejecuta exactamente esas dos pruebas cuando cambia el esquema o los ejemplos, las fuentes/tests Android o la implementación/tests de Vela. No ensambla APK/RPK.

### Comprobación reversible de un ejemplo

Copia a un directorio temporal `protocol/examples/`,
`wearable/src/common/protocol-wire.js`, `wearable/test/protocol-wire.test.mjs`
y `wearable/package.json`, conservando las rutas. Quita `rev` de
`protocol/examples/ok-state-set.json` en la copia. Ejecuta desde la raíz de la
copia el mismo comando de Node de arriba. La prueba debe salir con código 1 y
señalar `ok-state-set.json`. Con los archivos originales debe salir con código 0.

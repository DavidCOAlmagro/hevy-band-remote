# Quick app Vela

La PoC #18 muestra «Hello, world!» en una página para la pantalla de 212×520 de la Xiaomi Smart Band 10. El texto y el botón «Exit», de 64 px de alto, se sitúan en la parte central de la cápsula. El gesto atrás conserva el comportamiento del sistema y el botón llama a `app.terminate()`, que Xiaomi documenta sin declaración en el manifest. [Gesto atrás](https://iot.mi.com/vela/quickapp/en/guide/framework/script/lifecycle.html) · [API de salida](https://iot.mi.com/vela/quickapp/en/features/basic/app.html)

## Pruebas y compilación local

Desde `wearable/`, con Node.js 24 y npm:

```sh
npm test
npm ci
npm run build
python scripts/check-rpk.py
```

`npm test` revisa el manifest, el código de salida y el fallo de la compilación local si faltan los archivos de firma. Antes de `npm run build`, coloca tu par de firma de depuración en `sign/debug/private.pem` y `sign/debug/certificate.pem`. El comando exige ambos archivos y rechaza el certificado de ejemplo del toolkit. La gestión del par de firma corresponde a la #19. Tanto `sign/` como el RPK generado en `dist/` quedan fuera de Git.

La compilación usa `aiot-toolkit` 2.0.5 y `@aiot-toolkit/jsc` 1.0.10 con `--enable-jsc`. CI usa únicamente la firma pública de ejemplo, marca el RPK como **no instalable** y comprueba que el paquete contiene bytecode `.jsc` y cero archivos `.js`. El RPK se conserva solo durante el job. [Parámetros de compilación de Xiaomi](https://iot.mi.com/vela/quickapp/en/guide/start/toolkit-params.html)

La comprobación del encaje visual, el gesto atrás y el botón «Exit» en una pulsera corresponde a la prueba física #21.

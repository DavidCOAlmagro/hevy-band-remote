# tools

| Script | Para qué |
| --- | --- |
| `fetch-xiaomi-sdk.ps1` | Descarga temporalmente el ejemplo oficial, verifica el SHA-256 del AAR Xiaomi y lo copia a `android/band-link/libs/` solo si coincide |
| `test-fetch-xiaomi-sdk.ps1` | Prueba con un ZIP de muestra la descarga verificada, el rechazo por hash incorrecto y la conservación de un AAR existente distinto |
| `check_repo.py` | Sin claves, binarios ni permisos de red; enlaces locales correctos |
| `check_protocol.py` | Ejemplos contra el esquema (`pip install jsonschema`) |

Desde la raíz del repositorio, ejecuta `powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/fetch-xiaomi-sdk.ps1`. El script descarga el [ejemplo oficial de interconnect](https://iot.mi.com/vela/quickapp/zh/features/network/interconnect.html) en una carpeta temporal y extrae el AAR. Comprueba el SHA-256 del [ADR-0007](../docs/adr/0007-sdk-xiaomi.md) antes de copiarlo a `android/band-link/libs/xms-wearable-lib_1.4_release.aar`. Si ya hay un AAR con ese hash, termina sin cambios. Si hay uno distinto, falla y lo conserva.

Para probar el flujo sin descargar el SDK propietario, ejecuta `powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/test-fetch-xiaomi-sdk.ps1`.

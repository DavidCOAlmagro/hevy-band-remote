# tools

| Script | Para qué |
| --- | --- |
| `fetch-xiaomi-sdk.ps1` | Descarga temporalmente el ejemplo oficial, verifica el SHA-256 del AAR Xiaomi y lo copia a `android/band-link/libs/` solo si coincide |
| `test-fetch-xiaomi-sdk.ps1` | Prueba con un ZIP de muestra la descarga verificada, el rechazo por hash incorrecto y la conservación de un AAR existente distinto |
| `check_repo.py` | Sin claves, binarios ni permisos de red; enlaces locales correctos |
| `check_protocol.py` | Ejemplos contra el esquema (`pip install jsonschema`) |

En Windows PowerShell 5.1, ejecuta `powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/fetch-xiaomi-sdk.ps1` desde cualquier carpeta. El AAR se descarga y extrae en una carpeta temporal, se contrasta con el hash aprobado en ADR-0007 y después se instala en `android/band-link/libs/xms-wearable-lib_1.4_release.aar`. Si ya hay uno con ese hash, termina sin cambios; si hay uno distinto, falla y lo conserva.

Para probar el flujo sin descargar el SDK propietario, ejecuta `powershell.exe -NoProfile -ExecutionPolicy Bypass -File tools/test-fetch-xiaomi-sdk.ps1`.

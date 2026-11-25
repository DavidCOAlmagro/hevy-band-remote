# ADR-0007: el SDK de Xiaomi no se sube al repositorio

Estado: **aceptada**.

- **Decisión:** un script lo descarga del ejemplo oficial y comprueba su SHA-256 (`9c40fd1c5409bb948523d503af71e2978ae522c35636afe7d64f474c0f6bc195`).
- **Motivo:** es propietario y no hemos encontrado licencia de redistribución. CI compila los módulos que no lo necesitan.

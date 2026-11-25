# ADR-0003: la app no pide permiso de Internet

Estado: **aceptada**.

- **Decisión:** el manifest de Android no declara `INTERNET` y la quick app no declara `system.fetch`, `system.request` ni `system.uploadtask`.
- **Motivo:** hace comprobable que las notificaciones no salen del móvil por nuestra app (RNF-002 y RNF-007). Lo vigila `tools/check_repo.py`.

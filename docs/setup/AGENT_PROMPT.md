# Prompt para asignar una issue

Sirve para cualquier agente. Cambia `N`. Si la herramienta no tiene acceso a GitHub, pega también la issue.

```text
Resuelve la issue #N del repositorio hevy-band-remote.

1. Lee AGENTS.md y la issue completa con comentarios (gh issue view N --comments).
2. Comprueba que sus dependencias están cerradas. Si no, para y dime cuáles faltan.
3. Lee solo los documentos que cita la issue. No explores el resto.
4. Trabaja en la rama agente/N-<tema> y toca solo el alcance permitido.
5. No inventes APIs ni capacidades: cita documentación o capturas reales. Si falta un dato o un
   dispositivo, para y explica qué necesitas.
6. Escribe y ejecuta las pruebas de la issue, python tools/check_repo.py y, si tocas el protocolo,
   python tools/check_protocol.py. Pega la salida real.
7. Abre una PR con "Refs #N" usando la plantilla. No la fusiones ni cierres la issue.
8. No delegues en otros agentes. Tras dos intentos fallidos con lo mismo, para.

Entrega: resumen, archivos modificados, pruebas y resultado, limitaciones, trabajo pendiente e issue.
```

En Claude Code, antepón el agente: `Usa el agente android-developer para:`. Modelo según la etiqueta: `agent:cheap` → Haiku, `agent:medium` → Sonnet, `agent:architect` → Opus.

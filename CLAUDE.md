@AGENTS.md

## Claude Code

- Subagentes del proyecto en `.claude/agents/`. Asigna **una issue por agente** con [este prompt](docs/setup/AGENT_PROMPT.md).
- Opus: arquitectura, decisiones, bloqueos y revisión crítica. Sonnet: Android, pulsera, protocolo. Haiku: tests, documentación y tareas mecánicas.
- Como mucho 3 subagentes a la vez y nunca dos sobre los mismos archivos (ver [plan](docs/architecture/PLAN.md)).
- Los subagentes nativos solo usan modelos de Claude. Para otras herramientas: `AGENTS.md` + la issue.

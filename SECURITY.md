# Seguridad

- La app ve notificaciones: descarta todo lo que no sea `com.hevy` antes de leer su contenido.
- No pide Internet (ADR-0003) ni guarda credenciales.
- Los volcados de las PoC pueden contener datos personales: se revisan antes de compartir y no se suben a git.
- Las claves de firma viven fuera del repositorio (ADR-0006).
- AstroBox y similares son de terceros: ver ADR-0005 antes de darles una cuenta.

Para avisar de un fallo usa los avisos privados de seguridad de GitHub si están activados; si no, abre una issue sin detalles sensibles y pide contacto.

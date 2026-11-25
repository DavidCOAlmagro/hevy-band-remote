# ADR-0006: una identidad compartida para APK y RPK

Estado: **propuesta**.

- **Decisión:** mismo `applicationId` y `package` (`io.github.davidcoalmagro.hevybandremote`) y misma clave, generada en local y **fuera de git**.
- **Motivo:** `interconnect` lo exige. No se usa la clave que aiot-toolkit trae por defecto, porque es pública.
- **Consecuencias:** perder la clave obliga a reinstalar todo, así que hace falta una copia privada. CI compila sin la firma propia.

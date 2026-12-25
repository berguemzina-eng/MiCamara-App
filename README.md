# Mi Cámara

Ver la cámara de casa desde el móvil y la tele (Android), sin anuncios. Habla directamente con la cámara por el wifi (ONVIF y RTSP), sin pasar por ninguna nube.

**Descargar:** [MiCamara.apk](MiCamara.apk)

**Antes de usarla:** en la app de la cámara, activa **ONVIF** y ponle una contraseña. Es la que pide esta app.

## Por dentro

- `app/`: la app. En `red/` y `rtsp/` está la conversación con la cámara, sin nada de Android.
- `pruebas/`: una cámara de mentira y las pruebas en emuladores.
- Cada cambio en `main` se prueba, se compila y se publica solo (`compilar.yml`). Lo que diga `novedades.txt` es lo que cuenta la app al actualizarse.
- La llave de firma no está aquí: es el secreto `FIRMA` del proyecto.
- El reconocimiento de personas usa EfficientDet-Lite0, de Google (Apache 2.0).

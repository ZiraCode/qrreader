# Lector QR

Lector de códigos QR para Android: **sencillo, gratuito, sin anuncios y 100 % open source**.

Pensado para móviles modestos o antiguos: funciona desde Android 7.0 (2016),
no necesita conexión a Internet y pesa pocos megas.

## Qué hace

- Abre la cámara y lee códigos QR (todo se procesa en el móvil; nada se envía fuera)
- Muestra el resultado en letra grande
- Copiar, abrir enlace (con aviso de seguridad) y compartir
- Botón de linterna
- Vibra y suena al detectar el código (desactivable en Ajustes)
- Ajustes: vibración, sonido, política de privacidad y "acerca de"

## Qué NO hace

- No tiene publicidad, compras ni "valoraciones"
- No pide el permiso de Internet
- No recoge datos ni telemetría

## Requisitos

Android 7.0 (API 24) o superior.

## Idiomas

La app se muestra en el idioma del móvil, sin configurar nada.
Disponible en: **español, inglés (por defecto), alemán, francés, italiano,
chino y japonés**. En Android 13 o superior se puede elegir otro idioma solo
para esta app en los ajustes del sistema.

## Privacidad

Sin permiso de Internet y sin recogida de datos: todo ocurre en el móvil.
La [política de privacidad](https://ziracode.github.io/qrreader/privacidad.html)
está publicada en la web de Ziracode.

## Compilar

```
gradlew.bat assembleDebug
```

El APK de pruebas queda en `app/build/outputs/apk/debug/app-debug.apk`.

## Tecnologías

- Kotlin + Views + Material 3 (interfaz clásica y ligera)
- CameraX (Apache-2.0) para la cámara
- ZXing core (Apache-2.0) para la decodificación

## Licencia

MIT — ver [LICENSE](LICENSE).

Las dependencias principales (CameraX y ZXing) son Apache-2.0.

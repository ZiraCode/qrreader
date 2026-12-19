<div align="center">

<img src="docs/logo.png" width="112" alt="Icono de Lector QR">

# Lector QR

**Un lector de códigos QR para Android sencillo, gratuito y privado.**<br>
Sin anuncios. Sin rastreo. Ni siquiera tiene permiso de Internet.

[![Android 7.0+](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android&logoColor=white)](#requisitos)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](#tecnologías)
[![Sin permiso de Internet](https://img.shields.io/badge/permiso%20de%20Internet-ninguno-0F7B5F)](#privacidad)
[![Sin anuncios](https://img.shields.io/badge/anuncios-ninguno-0F7B5F)](#qué-no-hace)
[![Idiomas](https://img.shields.io/badge/idiomas-7-0F7B5F)](#idiomas)
[![Licencia: MIT](https://img.shields.io/badge/licencia-MIT-0F7B5F)](LICENSE)

[English](README.md) · **Español**

</div>

---

<table>
  <tr>
    <td align="center"><img src="docs/screenshot-scanner.png" width="200" alt="Cámara en directo con el visor"><br><sub><b>Escanear</b></sub></td>
    <td align="center"><img src="docs/screenshot-result.png" width="200" alt="Tarjeta de resultado al leer un código"><br><sub><b>Resultado</b></sub></td>
    <td align="center"><img src="docs/screenshot-history.png" width="200" alt="Historial agrupado por día"><br><sub><b>Historial</b></sub></td>
    <td align="center"><img src="docs/screenshot-settings.png" width="200" alt="Pantalla de ajustes"><br><sub><b>Ajustes</b></sub></td>
  </tr>
</table>

## Por qué Lector QR

Muchas apps de QR piden acceso a la red, muestran anuncios o recogen datos de
uso, solo para leer unos pocos caracteres de una imagen. Lector QR hace su
trabajo y nada más:

- 🔒 **Privada de serie**: la app no tiene permiso de Internet, así que nada puede salir del móvil.
- 🪶 **Ligera**: pesa pocos megas y funciona desde Android 7.0 (2016) en móviles modestos o antiguos.
- 🛡️ **Enlaces seguros**: cada enlace se revisa antes de abrirlo.
- 🌍 **Open source**: licencia MIT, todo el código está aquí.

## Qué hace

- Abre la cámara y lee códigos QR; todo se procesa en el móvil
- Muestra el resultado en letra grande
- **Copiar**, **abrir enlace** (con aviso de seguridad) y **compartir**
- Entiende redes wifi, contactos, teléfonos, correos, SMS y ubicaciones, y
  ofrece la acción adecuada: guardar la red, añadir el contacto, llamar,
  escribir o abrir el mapa, siempre en la app del sistema, donde confirmas.
  También funcionan los enlaces sin `https://` (como `www.ejemplo.com`)
- Zoom con pellizco, tocar para enfocar y botón de linterna para sitios oscuros
- Vibra y suena al detectar el código (se puede desactivar en Ajustes)
- Guarda un **historial** local de las últimas 50 lecturas, agrupado por día
- Ajustes: vibración, sonido, política de privacidad y "acerca de"

### Seguridad de los enlaces

Un QR puede esconder un enlace preparado para que el dominio que ves no sea el
que abre el navegador. Lector QR enseña siempre el dominio real en ASCII
(punycode), para que no se pueda imitar con letras parecidas de otros
alfabetos, y solo ofrece **Abrir** en enlaces sin ambigüedad: sin barras
invertidas, caracteres invisibles o de derecha a izquierda, trucos con
`usuario@` ni direcciones mal formadas.

## Qué NO hace

- ❌ No tiene publicidad, compras ni peticiones de "valórame"
- ❌ No pide el permiso de Internet
- ❌ No recoge datos, estadísticas ni telemetría
- ❌ No copia el historial en la nube (puede contener datos sensibles)

## Privacidad

Sin permiso de Internet y sin recogida de datos: todo ocurre en el móvil. La
cámara solo se usa para leer códigos y el historial se queda en el
almacenamiento local de la app.

Consulta la [política de privacidad](https://ziracode.github.io/qrreader/privacidad.html) completa.

## Requisitos

Android **7.0 (API 24)** o superior, con cámara.

## Idiomas

La app se muestra en el idioma del móvil, sin configurar nada:

**Español** · **English** (por defecto) · **Deutsch** · **Français** · **Italiano** · **日本語** · **中文**

En Android 13 o superior se puede elegir otro idioma solo para esta app en los
ajustes del sistema.

## Descarga

Próximamente en Google Play. Mientras tanto, puedes compilarla desde el código.

## Compilar

Hace falta **JDK 17** y el **Android SDK (plataforma 36)**; Android Studio
incluye ambos.

```bash
git clone https://github.com/ziracode/qrreader.git
cd qrreader

./gradlew assembleDebug        # macOS / Linux
gradlew.bat assembleDebug      # Windows
```

El APK de pruebas queda en `app/build/outputs/apk/debug/app-debug.apk`.
Para instalarlo en un móvil conectado:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Los tests unitarios (seguridad de enlaces, decodificación y tipos de contenido) se lanzan con `./gradlew test`.

<details>
<summary>Compilación firmada para publicar</summary>

`./gradlew bundleRelease` genera el bundle para Play con R8 y reducción de
recursos. Los datos de firma se leen de variables de entorno
(`LECTOR_STORE_FILE`, `LECTOR_STORE_PASSWORD`, `LECTOR_KEY_ALIAS`,
`LECTOR_KEY_PASSWORD`) o, si faltan, de un archivo `keystore.properties` en la
raíz del proyecto (ignorado por git). Sin ellos, el release se compila sin firmar.

</details>

## Tecnologías

| | |
|---|---|
| Lenguaje | Kotlin 2.2 |
| Interfaz | Views de Android + ViewBinding, Material 3 (DayNight) |
| Cámara | [CameraX](https://developer.android.com/media/camera/camerax) 1.6 (Apache-2.0) |
| Decodificación | [ZXing core](https://github.com/zxing/zxing) 3.5 (Apache-2.0) |
| Plataforma | minSdk 24 · targetSdk 36 · Java 17 |

Sin Jetpack Compose ni librerías de más: la interfaz clásica con Views mantiene
la app pequeña y rápida en móviles antiguos.

## Desarrollo

Lector QR lo ha construido un pequeño equipo de humano e IA:

| Rol | Quién |
|---|---|
| Líder de proyecto | [ZiraCode](https://ziracode.github.io) |
| Programador senior | **GLM-5.3** desde OpenCode |
| Programador junior | **Claude Opus**, diseño y revisión |

ZiraCode y GLM-5.3 planificaron el proyecto juntos, y el **100 % del código lo
escribió GLM-5.3**. Claude Opus participó como programador junior, aportando
tareas de diseño y de revisión del código.

## Licencia

Publicada bajo la [licencia MIT](LICENSE).
Las dependencias principales, CameraX y ZXing, son Apache-2.0.

---

<div align="center">
<sub>Hecho por <a href="https://ziracode.github.io">ZiraCode</a></sub>
</div>

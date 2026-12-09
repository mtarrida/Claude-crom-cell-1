# Icono Pincel (Android)

App Android para personalizar el icono de cualquier app de la pantalla de inicio
con un dibujo a pincel o un texto.

## Qué hace
1. **Elegir destino**:
   - pestaña **Apps**: todas las apps del launcher (con buscador);
   - pestaña **Accesos directos**: crea accesos desde las apps que lo ofrecen
     (contacto, llamada/mensaje directo, rutas de Maps…) o un **enlace web**, y
     personaliza su icono. Android no deja a una app normal leer los accesos que
     ya hay en la pantalla de inicio (solo el launcher puede), por eso se recrean aquí.
2. **Canvas cuadrado** (fondo transparente, se ve un damero):
   - **Texto**: se ajusta solo al canvas, Enter = nueva línea, interlineado pequeño,
     4 tipografías. Tres ajustes:
     - *Proporcional*: sin deformar;
     - *Formato cuadrado*: estira el bloque (el lado que se queda corto) a todo el canvas;
     - *Súper ajuste*: cada línea se estira a todo el ancho y las líneas se reparten la altura.
   - **Dibujo**: pincel con grosor variable según la velocidad, entrada redondeada y
     salida afilada (estilo pincel asiático suave) y suavizado automático. Cada trazo
     guarda su color. Deshacer / borrar. Grosor ajustable.
   - Paleta de colores + barra de tono para cualquier color.
3. **Aplicar como icono**: crea en la pantalla de inicio un acceso directo con tu icono
   y el nombre de la app, que la abre. Si ya existe, lo actualiza en el mismo sitio.
4. **Restaurar**: el acceso directo vuelve al icono original de la app (o se quita).

## Limitación de Android
Android no deja que una app cambie el icono de *otra* app. La forma estándar (la que usan
apps como "Shortcut Maker") es un acceso directo con icono propio. Para que "sustituya"
al original: aplica tu icono y quita el icono original de la pantalla de inicio
(mantener pulsado → *Quitar*, **no** desinstalar). Algunos launchers muestran un pequeño
distintivo en los accesos directos.

## Obtener el APK
Cada push que toque `android-icono-pincel/` compila el APK en GitHub Actions y lo publica
en **Releases** del repositorio (`IconoPincel.apk`). Ábrelo desde el móvil e instálalo
(permite "instalar apps desconocidas" para el navegador).

El APK se firma con una clave fija (`app/iconopincel.keystore`) para que las versiones
nuevas se instalen como actualización.

Compilar en local: `./gradlew assembleRelease` (requiere Android SDK).

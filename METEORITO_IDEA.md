# Meteorito – Idea cerrada (prototipo v1)

**Repositorio destino:** `mtarrida/meteorito-` (GitHub, privado; ojo al guion final)
**Estado:** idea cerrada, sin código. Empezar a programar solo cuando el usuario lo diga.

## Plataforma e instalación
- App instalable para **Android** (APK).
- Desde la primera versión, cada nueva versión se instala **como actualización** encima de la anterior:
  - Firmar **siempre con la misma clave**.
  - Subir el **número de versión** (`versionCode`) en cada entrega.
- Entrega: APK descargable desde GitHub (propuesto: Releases del repo).

## Pantallas
1. **Inicio**: solo un botón «Empezar».
2. **Juego**: un único escenario de prueba.
3. **Victoria**: al destruir el meteorito.
4. **Game over**: si un trozo golpea la nave, con opción de reintentar.

## Escenario
- Espacio interestelar, en **3D**.
- Un **meteorito grande en movimiento** (≈ 3 campos de fútbol).

## Nave
- Diseño provisional (inventado). Más adelante habrá una fase de diseño de naves.
- Vuelo libre: puede pasarse de largo, dar la vuelta y volver a encarar el meteorito.

## Controles
- **Inclinar el móvil** para dirigir: izquierda/derecha y también arriba/abajo.
- **Barra deslizante vertical** para la velocidad (más rápido / más lento).
- **Botón de disparo** en pantalla.

## Mirilla
- Mirilla tipo **radar militar**, **fija en el centro**.
- Se ilumina / cambia de color cuando el meteorito está centrado → momento de disparar.
- Pendiente de aclarar: el usuario mencionó «ocupar un 30% de la pantalla, quizá arriba» (¿tamaño de la mirilla o un mini radar aparte?).

## Meteorito
- Cada disparo lo **debilita**; a veces se **rompe**.
- Unas **6 roturas** en total; número y tamaño de trozos **al azar**.
- Los **trozos que se desprenden son peligrosos**: si golpean la nave → **game over**.
- Cuando queda pequeño, se destruye del todo → **victoria**.
- **Núcleo crítico** (tipo kriptonita) visible en el centro: si le aciertas, el meteorito **explota entero** → victoria. Solo si no supone mucha programación extra.

## Prioridad
- Prototipo rápido para testear. Lo mínimo que funcione.

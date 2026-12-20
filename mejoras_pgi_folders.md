# PGI Folders: nueva versión (especificación)

> Recopilación de lo hablado con Marçal (18 y 20 de diciembre de 2026). Parte se dictó por voz con ruido de fondo (aeropuerto): revisar.

## 0. Regla de trabajo

- La nueva versión se hace **en carpetas nuevas**. La versión actual no se toca ni se borra y debe poder recuperarse en cualquier momento (rama/tag en git + copia intacta).
- Las notas de Minimal Notes se **duplican**, nunca se mueven ni se borran del original.

## 1. Disposición de paneles

- Los paneles se acumulan a la **izquierda**. La **derecha** queda para el explorador y otros canvas.
- El panel de pines pasa a la izquierda, justo a la derecha del panel de proyectos.
- Arriba del todo del panel de pines, un **pin de Notas**: clic → el canvas central pasa a modo notas; Shift+clic → el canvas se divide (explorador + notas). El panel de notas puede ponerse flotante.

## 2. Panel de tiles (UltraTiles)

- **Se elimina** el panel de tiles de búsqueda en rutas (obsoleto; lo cubre el hiperbuscador).
- **Se mantiene** el panel de tiles de IDs de ultratags (distinct de los IDs). Cada parte de un ID separada por guion bajo funciona como etiqueta.
- Selección múltiple de tiles. Lógica por defecto **Y**, con un botón toggle **Y / O**. Sin más complicaciones.
- Con el plugin de notas instalado, los tiles filtran **ultratags y notas**:
  - Notas visibles → los tiles incluyen etiquetas de notas; si una etiqueta coincide con un ID de ultratag, se agrupan en un solo tile.
  - Notas no visibles → no aparecen tiles de notas.
  - Solo canvas de notas → solo etiquetas de notas del proyecto.
  - Canvas dividido → un filtro afecta a explorador y notas a la vez.
- Revisar qué ventana manda sobre el panel de tiles cuando hay varias ventanas abiertas.

## 3. Plugin de notas

Basado en Minimal Notes, simplificado.

### 3.1 Datos y almacenamiento
- Cada nota es un elemento propio, asociado a un proyecto (o a un tema de notas, ver 3.5), con **varias etiquetas/IDs** (equiparables a los IDs de ultratags).
- Las notas son **de cada usuario** y se guardan en la carpeta del plugin de notas, dentro de la carpeta de PGI Folders del usuario.
- El programa las lee al iniciar y en todo momento.

### 3.2 Tipos de nota
- **To-do inmediato** por proyecto: líneas de texto (imágenes opcionales) con checkbox; marcar hecho (queda en gris); ocultar/mostrar las hechas; reordenar arrastrando con asa de seis puntos. Para apuntar al instante lo que no se puede olvidar, también de otro proyecto.
- **Notas convencionales**: texto, imágenes y enlaces a ficheros.

### 3.3 Editor
- Encima de los botones de edición, un **campo de etiquetas** (no de filtro): palabras sin espacios; cada espacio crea una etiqueta. Sugiere mientras escribes etiquetas de otras notas e IDs de ultratags del proyecto; **Tab** acepta.
- Arrastrar un fichero a la nota crea un **enlace moderno**: título del fichero + 2 botones: *Abrir fichero* y *Ver en carpeta* (explorador enfocando el archivo).

### 3.4 Lista de notas
- Fila 1: primera línea del texto, cortada con puntos suspensivos (hace de título).
- Fila 2: fechas de creación y modificación.
- Fila 3 (si tiene): etiquetas como chips, de izquierda a derecha.
- Sin el botón de "enviar a otro artifact" de Minimal Notes (de momento).

### 3.5 Temas de notas fuera de proyecto
- Comando para crear un **tema de notas** sin carpeta real detrás.
- Sección propia **"Notas fuera de proyecto"**, separada de la lista de proyectos (como la de proyectos desincronizados).

### 3.6 Migración desde Minimal Notes
- Duplicar todas las notas actuales de Minimal Notes a PGI Folders, adaptando formato. Originales intactas.
- Los proyectos de Minimal Notes sin carpeta en PGI Folders entran en "Notas fuera de proyecto", para reubicarlos más adelante.

## 4. Exposición para agentes

- PGI Folders expone su estado de trabajo (canvas actual, ultratags, notas; sobre todo la nota abierta y las seleccionadas) para que otro agente lo lea fácilmente, igual que las otras apps expuestas.
- Una o varias notas pueden servir de contexto rico/rutina para Agente Trabaja (pasos, enlaces a ficheros, imágenes). Sin etiqueta especial obligatoria: el usuario etiqueta libremente (p. ej. `rutina memoria lead`).

## 5. Panel de chat con IA

- Desactivado por defecto, con todos sus scripts. Solo visible para el usuario creador.
- Pasa a ser un **plugin aparte** con módulo para conectar al servicio de IA de cada empresa.
- Detecta las sesiones abiertas de Claude Code o Codex; el usuario elige una.
- **Agente Trabaja**: workspace en la carpeta de instalación, con acceso al contenido de PGI Folders (sobre todo carpetas de ultratags). Si no existe, se crea antes de conectar; queda marcado y no se vuelve a preguntar.

## 6. Proyectos

- Al añadir una ruta nueva, preguntar si es **un proyecto** (un ítem de la lista) o **una carpeta contenedora de proyectos**.

## 7. Plugins (en general)

- Un plugin añade una función completa (p. ej. visor/marcador avanzado de PDFs; futuro "Fast Table", antes E+ Dashboard).
- Se integran exponiendo su información mientras están abiertos y guardando su trabajo como ultratags ligadas al fichero, para recuperar el estado al reabrirlo.
- Pendiente: si los plugins serán solo de Marçal o abiertos a otros.

## 8. Otras ideas comentadas (18 dic, por voz; sin detallar)

- Instalación: ejecutable en sitio fijo, con carpetas visibles de plugins, ultratags y otras.
- Ultratags compartidas por proyecto en un JSON dentro del proyecto, con menciones a usuarios → notificaciones en un panel nuevo.
- Detección automática de la ruta común de ACC; si no la encuentra, pregunta. Panel de controles con ubicación de ACC y lista editable de carpetas principales (confirmación al borrar).
- Registro único de usuario, idealmente con la cuenta Microsoft de la empresa.
- Botón de sugerencias que acumula peticiones en un fichero; rutina de los viernes en la que la IA las clasifica; el usuario prueba y acepta; autoactualización con aceptación del usuario.
- Pendiente comprobar: si hoy las ultratags van en un solo fichero o por proyecto.

## 9. Dudas abiertas

- Ruta exacta de la carpeta de PGI Folders del usuario y de la carpeta del plugin de notas.
- Dónde está hoy el JSON de Minimal Notes.
- Ruta del fichero de sugerencias.

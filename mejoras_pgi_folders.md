# PGI Folders: ideas de mejora

- **Posición del panel de pines (posibilidad):** que el panel de pines pueda quedar en la parte izquierda de la ventana, justo a la derecha del panel de proyectos.
- **Lógica general de paneles:** los paneles se van acumulando a la izquierda. La parte derecha queda, en general, para el explorador y otros canvas.
- **Panel de chat con IA (ahora muy a la derecha):**
  - Desactivado por defecto, con todos sus scripts relacionados. Solo visible para el usuario creador del aplicativo.
  - Pasa a ser un plugin aparte, que se instala quien lo quiera o quien tenga un servicio de IA que le da su empresa. Se preparará un módulo para conectarlo con ese servicio.
  - El plugin detecta las sesiones abiertas de Claude Code o Codex, y el usuario elige una.
  - **Agente Trabaja:** su workspace va en la carpeta de instalación del programa, con acceso al contenido de PGI Folders (sobre todo las carpetas de ultratags) para tener contexto.
  - Al invocar Agente Trabaja, si el workspace no existe, se crea antes de conectar. Una vez creado, queda marcado y no se vuelve a preguntar; se conecta directamente.
- **Notas (plugin) y panel de tiles:**
  - Cada nota es un elemento propio, con varios identificadores (etiquetas).
  - Con el plugin de notas instalado, el panel de tiles (UltraTiles) filtra tanto ultratags como notas.
  - Con el canvas dividido entre explorador y notas del proyecto, al usar los tiles se filtran los dos canvas a la vez.
  - Las notas van asociadas al proyecto, son de cada usuario y se guardan en la carpeta propia del usuario; en concreto, dentro de la carpeta del plugin de notas.
  - El programa lee las notas al iniciarse y en todo momento.
  - Filtrar notas por etiquetas se hace con el panel de UltraTiles, con lógica Y u O.

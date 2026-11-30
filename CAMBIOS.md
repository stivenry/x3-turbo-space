# Cambios respecto a la versión original

**Bugs críticos**
- Ahora existe el botón "Restaurar ajustes originales" (antes no había forma de revertir nada).
- El monitor de primer plano usaba la lista blanca como si fuera la lista de juegos: ahora usa los juegos detectados.
- El monitor usaba `queryUsageStats` (poco fiable): ahora usa `queryEvents`. Con Shizuku se concede el acceso de uso solo.
- La limpieza de RAM ya no mata apps de sistema actualizadas (Reloj, Teléfono, Seguridad MIUI...) ni el launcher/teclado/SMS/alarma activos, y solo detiene apps que realmente están corriendo.
- El estabilizador de red ya no deja `RUN_IN_BACKGROUND=ignore` permanente en 20 apps; las apps de la lista blanca quedan exentas del ahorro de datos.
- El panel flotante ya no roba el foco al juego (`FLAG_NOT_FOCUSABLE`).

**Honestidad de datos**
- Eliminadas las claves `touch.pressure.scale` / `touch.size.calibration` (no existen en Settings y no hacían nada). Se limpian al restaurar.
- La temperatura de CPU estimada se marca con `~`; el "FPS" sin SurfaceFlinger se etiqueta como Hz de pantalla.

**Rendimiento / batería**
- Eliminado el callback de Choreographer que despertaba el hilo principal 120 veces por segundo.
- La telemetría del HUD solo mide con el panel abierto; la del Lobby solo con la pantalla visible.
- El botón principal ya no compila ART en cada lanzamiento (sigue disponible en el panel).

**UI**
- Se pueden añadir juegos manualmente (botón +), la pantalla hace scroll y muestra el resultado de cada acción.
- ECO/BAL/DIABLO ahora fijan 60/90/120 Hz respectivamente.

**Proyecto**
- `gradlew` tenía finales de línea CRLF (falla en GitHub Actions): corregido + `.gitattributes`.
- Añadido `.gitignore`; eliminados `.gradle/` y `hola.txt`.
- `allowBackup=false`; dependencias no usadas eliminadas (navigation, viewmodel, icons-extended).

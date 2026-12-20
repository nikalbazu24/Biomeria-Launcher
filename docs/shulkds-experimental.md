# Integración experimental de ShulkDS — Biomeria

**Estado:** integración de laboratorio; la compilación y las pruebas en consola son necesarias antes de promoverla. No se publica una release ni se actualiza la app estable.

## Qué cambia

- Opción de compilación `-PbiomeriaShulkds=true`. Sin ella se mantiene Starling 0.9.0, el puente original y el identificador de la aplicación estable.
- La variante experimental usa ShulkDS 1.0.9 ARM64 (Minecraft Java 26.3). Descarga la versión fijada y valida el SHA-256 antes de extraer bibliotecas y recursos. No se incluye otro APK ni se instala una aplicación externa.
- Aplicación independiente: `com.biomeria.launcher.dual`, nombre «Biomeria (Doble pantalla)», muestra sin actualizaciones automáticas; sin token de reportes.
- Puente JNI específico para `SecondaryDisplay`, superficies gráficas, táctil, IME, bisagra, eventos de pantalla y telemetría de batería/hora. Las funciones del motor (minimapa, panel de inventario, crafteo, suspensión, FSR) provienen del ShulkDS fijado: todavía no se han validado en el hardware de Biomeria.
- Conserva el launcher, los biomas, las cuentas y los perfiles privados de Biomeria. `onStorage(null)` impide que ShulkDS seleccione su carpeta compartida. No se migra ningún mundo automáticamente.
- Se mantienen los canales de actualización del launcher deshabilitados para esta muestra y el instalador nativo deshabilitado. No se cargan bibliotecas de mods nativos externas hasta revisar su ABI; los otros motores conservan sus rutas existentes.

## Primera prueba

Instala la APK de depuración en Android ARM64 (Android 8 o superior). Elige **Probar ShulkDS** en el último paso de la bienvenida, o entra en **Mis mundos** y elige la tarjeta **Nether · ShulkDS**. Pulsa **Jugar** y completa la preparación que solicite el motor. Usa un mundo nuevo. Guarda, cierra y comprueba que puedes volver a entrar antes de probar la segunda pantalla. Si el motor falla, abre **Diagnóstico** desde la tarjeta. La muestra omite la descarga automática del mundo Java de ejemplo.

Esta muestra se instala también junto a la prueba Rust anterior. No desinstales esa prueba para instalar la nueva. Android no comparte los perfiles entre ambas.

## Segunda pantalla en Java

En una instancia Java (Bosque), abre **Doble pantalla**, activa la opción y elige **Mapa** como pestaña inicial. La muestra elige Mapa por defecto para nuevas configuraciones. Toca **Barra ↓** para mover la barra rápida arriba, ocultarla o volver a situarla abajo. La preferencia se conserva en el dispositivo. Los indicadores de FPS y batería se configuran en **Controles y HUD**.

| Entorno | Integración y límites |
| --- | --- |
| Rust 26.3 | Motor nativo de ShulkDS con su propia pantalla inferior. |
| Java 1.21.4 con Fabric | Mantiene el mod de Biomeria, con las nuevas lecturas y la barra del mapa. |
| Vanilla, Fabric y Quilt en el catálogo Java | Adaptador experimental con inventario, cuadrícula manual, contenedores compatibles y terreno. El libro de recetas depende de la API de cada versión. |
| NeoForge 1.21.4 | Adaptador experimental con nombres propios de NeoForge. |
| Bedrock externo | No proporciona datos a este adaptador Java. |

La ruta portátil requiere un runtime con `libinstrument.so`. El lanzador añade su propio JAR al inicio de la JVM, sin transformar las clases ni instalar Fabric en una instancia Vanilla. El observador espera al primer fotograma, usa el ejecutor del cliente y permite una sola lectura pendiente. Los comandos comprueban la sesión y se descartan al cambiar de mundo, pantalla o contenedor. No se fuerzan cargas de terreno. El juego conserva sus menús originales en la ruta portátil.

Las tablas de Vanilla son un subconjunto de [FabricMC/intermediary](https://github.com/FabricMC/intermediary) (CC0). Se regeneran con `python3 scripts/panel_symbols.py app/src/dualScreenMod/resources/panel`. NeoForge usa una tabla independiente para 1.21.4. La comprobación `scripts/verify_portable_panel.py` revisa los JAR incluidos y el arranque del adaptador. La prueba `scripts/panel_smoke.py` usa un cliente simulado y datos ficticios. Las dos reciben como argumento la ruta de la APK.

### Qué falta validar en el dispositivo

- Probar varias versiones con una partida nueva. Contrastar el contenido de las ranuras, el reloj y el rumbo con el juego y comprobar el cambio de dimensión.
- Abrir mesas, cofres y hornos. Comprobar que una orden enviada antes de cambiar de menú no actúa sobre el siguiente. Desconectar la segunda pantalla y comprobar el inventario original.
- El adaptador no traslada a Java el comercio rápido de aldeanos, la suspensión por bisagra ni la ocultación de la barra superior de ShulkDS. La fuente del mapa es el terreno de Biomeria. El radar y el editor de personaje siguen en la ruta del mod original.

## Mejoras del panel Java en esta rama

- El libro muestra primero las recetas que se pueden fabricar. Si la disponibilidad cambia, la receta seleccionada conserva su casilla mientras siga visible. Al cambiar de categoría o filtro, se limpia la selección.
- El mapa grande indica el rumbo del jugador en ocho direcciones. El norte sigue arriba.
- Al enviar los indicadores a la pantalla inferior, los FPS también se trasladan. Si la segunda pantalla se desconecta, vuelven a la principal.

## Origen y licencias

ShulkDS [v1.0.9](https://github.com/NaiSenshin/ShulkDS/releases/tag/v1.0.9), commit [969b090d034316365c84a70ce03a7405dc71ba4c](https://github.com/NaiSenshin/ShulkDS/tree/969b090d034316365c84a70ce03a7405dc71ba4c).

SHA-256 del APK ARM64: `692a2ca381fb7912d2897bacab6cf81521c22a665bb73c0b222a0b60ea6ecb1e`.

Los archivos de `app/src/shulkds/java` son el puente Android de ShulkDS y una adaptación de la actividad de Biomeria. Se conservan el aviso combinado (MIT/LGPL-3.0), los avisos de terceros y textos de licencia en `app/src/shulkds/assets/shulkds`. El fuente correspondiente al binario se encuentra en el commit fijado; allí se puede compilar con las instrucciones de upstream (`python3 packaging/android/build_apk.py --profile fast`). La distribución pública requiere revisar todas las obligaciones de LGPL-3.0 y componentes incluidos, incluida la posibilidad de reemplazar/reconstruir el motor. No se han incorporado archivos de juego de Minecraft.

## Compilación

```sh
gradle testDebugUnitTest assembleDebug -PbiomeriaShulkds=true
python3 scripts/verify_shulkds_apk.py app/build/outputs/apk/debug/app-debug.apk app/build/downloads/shulkds-1.0.9-arm64-v8a.apk
```

En GitHub Actions, el flujo `Biomeria - ShulkDS experimental` compila sólo esta rama, firma con la llave de depuración y publica un artefacto temporal, no una release. El identificador de aplicación se verifica antes de aceptar el artefacto.

## Pruebas físicas pendientes (no declarar estable hasta completarlas)

- Instalar junto a Biomeria estable; comprobar que ninguna partida o configuración anterior cambia.
- Entrar en Mis mundos, elegir Nether y crear dos tarjetas Rust y comprobar que sus mundos, opciones y archivos se mantienen separados al alternarlas.
- Preparación inicial y arranque en un ARM64 de una pantalla, AYN Thor y Retroid Pocket Duo.
- Inventario, mapa, crafteo, intercambio, cursor, mando, teclado, giro, resolución y reconexión de la segunda pantalla.
- Cerrar/abrir la tapa varias veces; comprobar guardado local, recuperación, ausencia de bloqueo y manejo distinto del multijugador.
- Evaluar FSR, generación de fotogramas y Distant Horizons con tiempos de frame, temperatura, batería y latencia de entrada; no prometer mejoras de FPS sin mediciones.
- Cerrar y reiniciar el juego, importar/exportar un mundo de prueba, exportar diagnóstico y verificar que ningún actualizador instala ShulkDS autónomo.
- Compilar la variante estable sin la propiedad y ejecutar sus verificaciones de APK para descartar regresiones.

## Próximas fases

Tras validar este motor, unificar los ajustes de doble pantalla y suspensión con Java, ampliar su soporte a versiones compatibles, y probar el panel Java con inventarios grandes y varias resoluciones. No se cambia `main` ni se reemplaza Starling en producción hasta superar las pruebas.

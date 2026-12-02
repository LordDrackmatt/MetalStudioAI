# MetalStudio Score 0.14.0

Proyecto Android Kotlin basado en alphaTab 1.9.0 (MPL-2.0).

## Incluye
- Abrir partituras compatibles con alphaTab desde el almacenamiento Android.
- Renderizado de partitura y reproducción.
- Cambio de pista visible y exportación GP7.
- Creación de una partitura nueva con entrada secuencial de traste, cuerda y figura.
- Deshacer la última nota introducida y borrar las notas de una partitura nueva.
- Definir título y tempo (30–300 BPM) para las partituras nuevas; al aplicar se vuelve a generar la partitura.

## Limitaciones importantes
- Es código fuente, no un APK.
- No se ha compilado ni probado en un dispositivo Android en este entorno.
- La edición de título/tempo y las operaciones de notas son para partituras nuevas. Los archivos importados se mantienen sin modificaciones desde estos controles.
- Aún no hay selección y edición de notas dentro de archivos GP importados, acordes, silencios, articulaciones, historial completo ni pruebas de fidelidad de ida y vuelta.
- Exportar a GP7 no garantiza conservar todas las funciones exclusivas de GP8.

## Compilación
Abrir el proyecto en Android Studio con JDK y Android SDK compatibles con la configuración Gradle.

## Licencia
alphaTab se distribuye bajo MPL-2.0. Incluir sus avisos y licencia al distribuir la aplicación.


## Versión 0.7.0
- El selector de pistas recorre cada pista individualmente y, al terminar, vuelve a mostrar la partitura completa.
- Al cargar una partitura nueva se restablece automáticamente la vista de todas las pistas.
- Esta versión sigue siendo código fuente Android; no se ha generado un APK en este entorno.


## Versión 0.8.0
- Primera herramienta de edición directa de una nota de guitarra/bajo en una partitura importada: permite localizarla por pista, pentagrama, compás, voz, pulso y posición dentro del acorde (índices desde 0), y cambiar traste y cuerda.
- Deshacer la última edición directa de nota importada.
- Tras el cambio se vuelve a renderizar la partitura y se recarga el MIDI para la reproducción.
- Esta edición inicial no altera deliberadamente la duración ni los efectos asociados a la nota. No es todavía un editor completo ni tiene selección táctil automática de notas.
- No compilado ni probado en dispositivo en este entorno. Debe validarse con copias de archivos GP antes de usarlo con partituras importantes.


## Versión 0.10.0
- La edición de una nota en una partitura importada ahora también permite cambiar la figura rítmica (redonda hasta 1/256) y añadir 0, 1 o 2 puntillos.
- La operación guarda los valores rítmicos anteriores junto con traste y cuerda para poder deshacer la última edición completa.
- Se actualizan las duraciones calculadas del pulso, se vuelve a renderizar y se regenera el MIDI de reproducción.
- La herramienta sigue localizando la nota mediante índices manuales desde 0; no es aún selección directa con el dedo ni historial múltiple.
- Código fuente no compilado ni probado en dispositivo en este entorno. Usar copias de seguridad de las partituras para las primeras pruebas.


## Versión 0.11.0
- En partituras nuevas se pueden introducir acordes de varias notas simultáneas mediante pares traste.cuerda (sintaxis de acordes alphaTex).
- Se pueden insertar silencios con la figura rítmica elegida.
- Los acordes y silencios se integran en la secuencia de entrada y se pueden deshacer con DESHACER ÚLTIMA.
- La sintaxis de acordes y silencios está documentada por alphaTab; la herramienta de entrada sigue limitada a partituras nuevas y a una guitarra de afinación fija.
- Código fuente no compilado ni probado en dispositivo en este entorno.


## Versión 0.12.0
- Se añade la acción BANDA 5 PISTAS para generar una partitura alphaTex con guitarra rítmica, guitarra solista, bajo, batería y teclados.
- Cada pista usa su configuración de instrumento; guitarra y bajo tienen afinaciones propias, batería usa articulaciones General MIDI y teclados usan notas de altura definida.
- La plantilla incluye un compás de patrones iniciales de ejemplo para que la partitura sea visible y reproducible desde el primer momento.
- Esta función crea una plantilla multipista; todavía no incorpora un editor completo de patrones independientes por pista ni edición de batería desde controles específicos.
- Basado en la sintaxis documentada de alphaTex para pistas múltiples, instrumentos, afinaciones y articulaciones.
- Código fuente no compilado ni probado en dispositivo en este entorno.


## Versión 0.13.0
- La plantilla multipista permite añadir pistas nuevas eligiendo guitarra rítmica, guitarra solista, bajo, batería, teclados o cuerdas.
- Permite quitar la última pista; si se intenta dejar la partitura sin pistas, se conserva una guitarra como mínimo.
- Cada pista añadida recibe un patrón de demostración inicial y la composición se reconstruye como un único documento multipista alphaTex.
- La gestión de pistas solo está habilitada para la plantilla multipista creada dentro de la app. No modifica la estructura de archivos Guitar Pro importados.
- Los patrones son ejemplos de arranque, no arreglos completos. La edición independiente del contenido de cada pista y su conservación al modificarla quedan pendientes.
- Código fuente no compilado ni probado en dispositivo Android en este entorno.


## Versión 0.14.0
- Se incorpora un selector de pistas para la plantilla multipista y un campo de patrón AlphaTex independiente para la pista seleccionada.
- Permite editar el contenido de cada pista (guitarras/bajo mediante traste.cuerda y acordes; teclados/cuerdas mediante alturas; batería mediante articulaciones AlphaTex) y reconstruir la partitura completa manteniendo los patrones de las demás pistas.
- Los cambios se guardan en el modelo interno de la plantilla y se incluyen al exportar la partitura con GUARDAR GP7.
- Esta edición por patrón solo funciona con bandas creadas dentro de la aplicación; no edita pistas de Guitar Pro importados ni ofrece aún edición gráfica nota a nota en cada instrumento. La entrada es texto AlphaTex, no un editor visual completo.
- Se limita el campo a una sola línea y se bloquean directivas y llaves para evitar que el patrón introduzca estructura externa de pista.
- Código fuente no compilado ni probado en dispositivo Android en este entorno.


## Corrección 0.14.1 (fuente)
- Se corrigió el acceso a las colecciones del modelo alphaTab: sus colecciones expuestas por la API Kotlin/JS se consultan mediante `length`, no mediante `size`, `isEmpty()` o `lastIndex`.
- El cambio afecta al selector de pistas y a la validación de índices al editar una nota importada.
- Esta corrección se ha aplicado al código fuente. No se ha podido ejecutar una compilación Android completa en este entorno; debe validarse con GitHub Actions antes de instalar la APK.

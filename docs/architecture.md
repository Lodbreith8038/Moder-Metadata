# Arquitectura y decisiones de Moder-Metadata

Este documento explica **por qué** se tomaron las decisiones importantes del proyecto.
Se completa a medida que avanza el trabajo.

## Módulos Maven

### Por qué el proyecto está dividido en módulos

- La consigna pide un `pom.xml` padre con módulos. Cada módulo es un subproyecto con su propio
  `pom.xml`, y en él se declara qué otros módulos puede usar.
- Así el compilador obliga a respetar el diseño. `adaptive-core` no depende de `plugins-java` ni de
  `plugins-scala`: si alguien escribiera `new LecturaRapida()` en el núcleo, no compilaría. La única
  forma de usar las estrategias es crearlas por su nombre con Reflection.
- `launcher` recibe las estrategias con alcance `runtime`: están ahí al ejecutar, pero su código no
  puede nombrarlas.

| Módulo | Paquetes y clases | Usa |
| --- | --- | --- |
| `plugin-api` | `adaptacion`: `Estrategia`, `EstrategiaBase`, `Resultado`, `Contexto` | nadie |
| `domain` | `analisis`, `ia` y `edicion` | nadie |
| `adaptive-core` | `adaptacion`: `Monitor`, `Regla`, `ConfiguracionAdaptativa`, `CargadorEstrategias`, `SelectorEstrategia`, `MotorAdaptativo` | `plugin-api` y Gson |
| `plugins-java` | `estrategias`: `LecturaRapida`, `LecturaSegura` | `plugin-api` y `domain` |
| `plugins-scala` | `estrategias`: `LecturaPrecisa` (Scala) | `plugin-api` y `domain` |
| `persistence` | `persistencia`: `ConexionSQL`, `HistorialDAO` | `domain` y el driver de SQL Server |
| `launcher` | `Main` y `ui` | todos (las estrategias, solo al ejecutar) |

- Los paquetes no cambiaron de nombre: el código es el mismo, solo se repartió en carpetas de módulo.
- `plugin-api` y `adaptive-core` comparten el paquete `adaptacion` porque el contrato y el núcleo son
  la misma parte del sistema. Aun así, el contrato tiene que ir aparte, para que los plugins lo usen
  sin depender del núcleo.
- Las pruebas de `adaptive-core` sí usan las estrategias reales, para probar la Reflection y los tres
  escenarios. Pero solo con alcance `test`: el código del núcleo sigue sin poder nombrarlas.
- Los archivos de ejemplo de las pruebas están una sola vez, en `domain`, que los comparte con los
  demás módulos en un "jar de pruebas" (`test-jar`).
- `config/adaptacion.json` y `.env` están en la raíz. IntelliJ y las pruebas se ejecutan desde la
  carpeta de cada módulo, así que el programa busca esos archivos en la carpeta actual y, si no están,
  en las de arriba, sin salir del proyecto.

### Por qué el Maven Wrapper (`mvnw` y `mvnw.cmd`)

- `mvnw` (Linux y Mac) y `mvnw.cmd` (Windows) descargan la versión exacta de Maven del proyecto
  (3.9.16, escrita en `.mvn/wrapper/maven-wrapper.properties`) y compilan con ella. Así cualquiera
  compila igual con `./mvnw clean verify`, sin instalar Maven.

### Por qué Doxygen

- Genera una página web con la documentación del código a partir de los comentarios `/** ... */`.
- El `Doxyfile` dice qué carpetas leer y dónde dejar la página (`docs/doxygen/`).
- Doxygen no entiende Scala, así que la clase de Scala se documenta con los comentarios de su archivo.

## Base de datos

### Por qué SQL Server en un contenedor de podman

- Cada integrante tiene **su propia base**, igual para todos, creada con un solo comando
  (`bash db/podman-local.sh`). No depende de qué tenga instalado cada PC.
- Si algo se rompe, se borra el contenedor y se vuelve a crear en segundos.
- La base compartida de MonsterASP queda como alternativa: el mismo `db/schema.sql`
  sirve para las dos, y cambiar de una a otra es cambiar tres líneas del `.env`.

### Por qué las credenciales van en `.env`

- La consigna pide que no haya credenciales en GitHub. El archivo `.env` lo ignora git;
  al repositorio solo se sube `.env.example`, que tiene las claves vacías.
- El programa no depende de la configuración de IntelliJ: cualquier forma de ejecutarlo
  (IntelliJ, terminal, otra PC) lee el mismo `.env`.
- El formato `CLAVE=valor` es el que ya entiende `java.util.Properties`,
  así que no hace falta ninguna librería para leerlo.
- Java no se conecta como administrador (`sa`), sino con un usuario propio (`moder_app`)
  que solo tiene permisos sobre la base del proyecto.

### Por qué estas tres tablas

| Tabla | Para qué |
| --- | --- |
| `Formato` | Datos fijos que el programa siempre usa: los bytes con los que empieza cada tipo de archivo y la clase que sabe leerlo. Tenerlos en una tabla permite añadir un formato sin cambiar el código del núcleo, y luego crear la clase por su nombre con Reflection. |
| `Historial` | Un registro por archivo analizado. Guarda la **ruta original antes de modificar** el archivo, los bytes de firma que realmente se leyeron y qué estrategia se usó y por qué (el registro que pide el sistema adaptativo). |
| `Metadatos` | Los datos leídos, uno por fila (grupo, clave, valor). Está separada de `Historial` porque cada archivo tiene una cantidad distinta de metadatos (relación uno a muchos). |

- `Metadatos` se borra sola si se borra su registro de `Historial` (`ON DELETE CASCADE`),
  así no quedan datos huérfanos.
- El script solo crea lo que falta y nunca borra nada: se puede ejecutar varias veces
  y también sobre una base que ya tenía la versión anterior de las tablas.

## Lectores de formato

### Por qué una clase abstracta `AnalizadorBase`

- Todos los formatos (PNG, JPG, PDF y Office) se reconocen igual: comparando los primeros
  bytes del archivo con una **firma** fija. Esa comparación se escribe una sola vez en el padre.
- Cada formato se lee distinto (bloques de PNG, segmentos de JPG, archivos dentro del ZIP de Office),
  así que cada hijo **solo** implementa `firma()` y `leerContenido()`.
- `analizar()` es `final`: define los pasos fijos de cualquier análisis (leer y, si el archivo
  está cortado, avisar) y ningún hijo puede saltárselos. Es el patrón *Template Method*.
- Las ayudas para leer bytes (`leerEntero`, `buscarCero`) estaban copiadas en varias clases;
  ahora están en el padre y los hijos las heredan.
- Resultado: añadir un formato nuevo es crear una clase hija y registrarla; no se toca ninguna otra.

### Por qué una interfaz `Analizador` además de la clase abstracta

- La interfaz es el **contrato** que ve el resto del programa (`RegistroAnalizadores`, la ventana).
- La clase abstracta es una **ayuda** para quien implementa el contrato. Un lector muy distinto
  podría implementar la interfaz directamente sin heredar de `AnalizadorBase`.

### Por qué Office y PDF se leen sin librerías externas

- **Word, Excel y PowerPoint** (.docx, .xlsx, .pptx) son un ZIP con XML dentro. Java ya trae
  `java.util.zip.ZipFile` para abrirlo, y el archivo `docProps/core.xml` usa las mismas etiquetas
  que el XMP de las imágenes (`dc:creator`, `dc:title`...), así que se reutiliza `LectorXmp`
  en vez de escribir otro lector.
- Los tres tipos de Office los lee **una sola clase** (`AnalizadorOffice`): empiezan con la misma
  firma (`50 4B 03 04`, la de cualquier ZIP) y tienen las mismas partes; solo cambia la carpeta
  del contenido (`word/`, `xl/` o `ppt/`), que se usa para decir qué tipo es.
- Formatos que se dejaron fuera a propósito: `.doc` antiguo (binario muy complejo), WebP, TIFF,
  HEIC y LibreOffice. Los cuatro tipos elegidos (PNG, JPG, PDF y Office) cubren los archivos
  que más se comparten y donde las herramientas de IA dejan su marca.
- **PDF** es texto mezclado con bloques comprimidos. Los datos de autor y programa están en el
  diccionario `Info` y en un bloque XMP. Se buscan con expresiones regulares (`java.util.regex`)
  y los bloques comprimidos (`ObjStm`) se abren con `java.util.zip.Inflater`, el mismo
  descompresor que ya usaba PNG (por eso se movió a `AnalizadorBase`).
- Librerías como Apache PDFBox o Apache POI hacen esto y mucho más, pero pesan varios MB y
  esconden justo lo que el proyecto quiere mostrar: cómo está guardada la información dentro
  de cada archivo, byte a byte.
- Comprobación: con 14 PDF reales, los datos de título, autor, programa y páginas coinciden
  con los de `pdfinfo` (herramienta de referencia de Linux) en 56 de 56 casos.

## Sistema adaptativo

### Por qué el contrato es una interfaz genérica `Estrategia<E, S>`

- La consigna pide una función intercambiable: varias implementaciones que hacen lo mismo de
  distinta forma, y el sistema elige una mientras corre. La interfaz es ese "mismo trabajo".
- El núcleo (Monitor y selector) solo conoce `Estrategia`, nunca `LecturaRapida` ni la clase de
  Scala. Así cambiar de implementación no obliga a tocar el núcleo (**polimorfismo**).
- Es **genérica** (`E` = entrada, `S` = salida) para no atarla a archivos: en este proyecto
  `E = File` y `S = ResultadoAnalisis`.
- `soporta()` es un método `default`: por defecto toda estrategia sirve, y solo la que tenga
  límites lo cambia.

### Por qué `Contexto` y `Resultado` son `record`

- Son datos que solo se leen: un `record` da constructor, getters, `equals` y `toString` sin
  escribirlos, y no se puede modificar por error (**encapsulamiento**).
- `Contexto` lleva las **dos métricas** de la consigna: latencia media y tasa de error.
- `Resultado` lleva lo que el Monitor necesita de cada ejecución: quién la hizo, cuánto tardó
  y si falló.

### Por qué una clase abstracta `EstrategiaBase`

- Toda estrategia debe cronometrarse y no puede tumbar el programa si un archivo falla.
  Eso se escribe una vez en el padre (`ejecutar()`, que es `final`) y cada hija solo escribe
  `procesar()`. Es el mismo patrón *Template Method* que `AnalizadorBase`.
- La estrategia de Scala también hereda de esta clase Java: es la prueba de que Java y Scala
  comparten el mismo contrato en la misma JVM.

### Por qué Java 21

- La consigna fija Java 21 LTS para todo el equipo. En el `pom.xml` se usa
  `maven.compiler.release = 21`, que además impide usar sin querer funciones de Java más nuevo.

### Las tres estrategias y cuándo se usa cada una

| Estrategia | Lenguaje | Se usa cuando | Qué hace |
| --- | --- | --- | --- |
| `LecturaPrecisa` | Scala | Todo va bien (por defecto) | Análisis normal + huella SHA-256 + comprueba que la extensión coincida con el contenido + probabilidad de IA |
| `LecturaRapida` | Java | La latencia media pasa de 100 ms | Solo el análisis normal: lee los bloques de metadatos y salta píxeles y páginas |
| `LecturaSegura` | Java | Falla más del 5 % de los archivos | Comprueba que el archivo se pueda leer y que tenga la marca de cierre de su formato, y explica qué le falta |

- La **precisa es la de por defecto** porque, si el sistema va rápido y sin errores, puede
  permitirse lo más completo. Es la más lenta porque la huella obliga a leer el archivo entero.
- Si llegan archivos pesados, la huella dispara la latencia y el sistema pasa a la **rápida**,
  que no recorre el archivo entero. Cuando pasan los pesados, la media baja y vuelve a la precisa.
- Si empiezan a fallar archivos, pasa a la **segura**, que explica por qué (por ejemplo
  "falta la marca final FF D9": el JPG está cortado).
- La regla de errores va **antes** que la de latencia: si hay archivos rotos, importa más
  entender qué pasa que ir rápido.

### Por qué la estrategia precisa está en Scala

- La consigna pide al menos una implementación en Scala que cumpla el mismo contrato Java.
- Scala encaja con esta parte: la probabilidad de IA y la comprobación de la extensión son
  "si el dato tiene esta forma, entonces...", que en Scala se escribe con *pattern matching*
  (`match` con `case` y condiciones), más claro que una cadena de `if`.
- La clase de Scala hereda de `EstrategiaBase` (Java) y usa `RegistroAnalizadores` (Java).
  El código Java nunca la nombra: la crea por su nombre con Reflection.

### Por qué el Monitor usa una "ventana"

- Solo recuerda los últimos resultados (5, configurable). Así reacciona a lo que pasa ahora:
  si los archivos dejan de fallar, la tasa de error baja y el sistema vuelve a la normalidad.
- No decide nada hasta tener 3 medidas (`minimoMuestras`), para no cambiar por un solo archivo.
- Quien crea el Monitor le dice qué cuenta como fallo (un `Predicate`, es decir, una lambda).
  Así el Monitor no depende de cómo es un `ResultadoAnalisis`.

### Por qué las reglas y las clases están en `config/adaptacion.json`

- Cambiar un umbral o una estrategia no obliga a recompilar: basta con editar el archivo
  y volver a abrir el programa. Sirve para el "cambio en vivo" de la defensa.
- Las reglas se comprueban al cargar (una métrica mal escrita se detecta al arrancar).
- Se lee con Gson, la única librería externa añadida para esto: Java no trae lector de JSON.

### Por qué Reflection (`CargadorEstrategias`)

- El núcleo solo conoce el contrato `Estrategia`. Las clases concretas salen de la
  configuración como texto y se crean con Reflection en tres pasos:
  **descubrir** (`Class.forName`), **validar** (que cumpla el contrato, que no sea abstracta,
  que tenga constructor sin parámetros) y **construir** (`newInstance`).
- Todas se crean al arrancar, no a mitad de un lote: si una clase no existe, el aviso es inmediato.

### Pruebas de los tres escenarios

Probado con un lote que mezcla archivos normales, seis archivos de 300 MB y archivos dañados:

1. **Normal**: usa `precisa` ("Todo en orden").
2. **Lote pesado**: al cuarto archivo grande la latencia media llega a 114 ms y cambia a `rapida`;
   cuando vuelven los archivos normales, regresa a `precisa`.
3. **Archivos dañados**: al segundo JPG roto la tasa de error llega al 20 % y cambia a `segura`,
   que explica "falta la marca final FF D9".

## Resumen de origen en la ventana

- Arriba del veredicto se muestran tres datos para personas: **Creado con**, **Fecha de creación**
  y **¿Modificado?** (sí o no y, si es sí, con qué programa). Lo calcula `ResumenOrigen`.
- Solo se usan datos guardados **dentro** del archivo. Las fechas del sistema operativo no
  sirven: cambian cada vez que el archivo se copia o se descarga.
- "Creado con" se busca en este orden: datos propios de generadores de IA (ComfyUI, Stable
  Diffusion...), programa de Office, programa del PDF, cámara, C2PA, XMP y EXIF.
- "¿Modificado?" compara la fecha de creación con la de última modificación que guarda cada
  formato (EXIF, XMP, PDF, Office). Si no hay fechas, responde "No" porque no hay señales.
- Los datos técnicos (bits, tipo de color, codificación...) se ocultan por defecto y se pueden
  ver con la casilla "Ver datos técnicos": no ayudan a saber de dónde viene el archivo.

## Historial en la base de datos

### Por qué `HistorialDAO` (patrón DAO)

- Toda la comunicación con SQL Server está en una sola clase: guardar, listar, actualizar y borrar
  (CRUD). La ventana no escribe SQL; si mañana cambia la base, solo se toca esta clase.
- Todas las consultas usan `PreparedStatement` con `?`: un nombre de archivo con comillas o
  símbolos raros nunca puede alterar la consulta (evita la inyección SQL).
- Guardar un análisis son varias filas (una en `Historial` y muchas en `Metadatos`). Se hace en
  una **transacción**: o se guarda todo o nada, nunca un registro a medias.
- Los metadatos se insertan en lote (`addBatch`), mucho más rápido que uno por uno.
- Si la base no está disponible, la ventana lo avisa una vez y sigue funcionando sin guardar.

### Antes y después de una modificación

- Cada copia modificada es otra fila de `Historial` con `IdOrigen` apuntando al original.
  Así quedan guardados los metadatos de antes (los del original) y los de después (los de la copia).
- Si se borra el original, la copia se conserva pero queda sin origen (SQL Server no permite
  borrar en cascada una tabla que se apunta a sí misma).

## Quitar rastros de IA

### Por qué cambiar por texto aleatorio del mismo largo

- Si el texto nuevo ocupa lo mismo, nada se mueve dentro del archivo y no hace falta reconstruir
  su formato: el mismo código sirve para JPG, PNG y PDF. Solo PNG necesita recalcular su suma de
  control (CRC) y Office se reescribe porque sus datos van comprimidos dentro de un ZIP.
- Se rellena con caracteres aleatorios y no con datos falsos creíbles (una cámara o un programa
  inventado): el objetivo es mostrar lo fácil que es borrar la marca, no hacer pasar una imagen
  de IA por una foto real. Por eso el detector avisa que "sin pistas" no prueba que sea real.
- El original nunca se toca: siempre se crea una copia `_sin_ia`.

### Por qué se niega en algunos casos

- Si el archivo está dañado, o el dato está comprimido (por ejemplo un prompt en `zTXt` de PNG),
  no se intenta: se explica por qué. Es más seguro que arriesgarse a romper el archivo.
- Después de crear la copia se comprueba: que se lea sin errores, que siga siendo del mismo
  formato, que el detector ya no encuentre IA y, en imágenes, que los píxeles sean idénticos.
  Si algo falla, la copia se borra.

## Pruebas automáticas

- 21 pruebas JUnit 5, una clase por parte del programa: lectores, resumen de origen, Monitor,
  selector (los tres escenarios), Reflection, motor, estrategias, editor y base de datos.
  JUnit las cuenta como 31 porque tres se repiten con varios archivos de ejemplo.
- Solo se dejaron las que prueban lo principal de cada parte, para que cada una se pueda explicar.
- Cada módulo tiene sus pruebas en su propia carpeta `src/test`.
- Los archivos de ejemplo están en `domain/src/test/resources/archivos` y no tienen datos personales.
- Las pruebas de la base comprueban el CRUD completo y se saltan solas si no hay base.
- Una de ellas encontró un error real en `listar()` (una copia sin original aparecía con
  origen 0 en vez de vacío), que se corrigió.
- `./mvnw clean verify` las ejecuta, y JaCoCo junta la cobertura de todos los módulos en un solo
  informe (`launcher/target/site/jacoco-aggregate/index.html`). La ventana (Swing) no tiene pruebas
  automáticas: se prueba a mano.
- `target/` no se sube a GitHub, así que el último reporte está copiado en `docs/reportes/`.

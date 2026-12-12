# Moder-Metadata

Aplicación de escritorio en Java, inspirada en ExifTool. Analiza archivos PNG, JPG, PDF y de Office
(Word, Excel y PowerPoint) y muestra la metadata que guardan por dentro: con qué programa o cámara se
crearon, fechas, autor y otros datos. Todo se lee directamente en Java, sin ExifTool ni librerías de metadata.

Para reconocer cada archivo no se fía de la extensión: lee sus primeros bytes, que son la "firma" de
cada formato. Después busca dentro del archivo los bloques donde se guarda la metadata: EXIF, XMP,
C2PA, el diccionario de un PDF o los XML de Office.

Además:

- busca rastros de que el archivo se hizo con IA;
- mientras corre, elige la forma de leer cada archivo según cómo fueron los anteriores (sistema adaptativo);
- guarda un historial en SQL Server;
- si se lo pides, crea una copia sin los rastros de IA, sin tocar el original.

## Cómo funciona

1. Arrastras archivos o carpetas a la ventana, o los eliges con los botones.
2. Por cada archivo, el **sistema adaptativo** mira cómo fueron los últimos 5 y elige una de las tres
   estrategias: Precisa (Scala), Rápida o Segura (Java).
3. La estrategia analiza el archivo: reconoce el formato por la firma y lee su metadata.
4. Se buscan rastros de IA, y la ventana muestra un resumen (¿Hecho con IA?, Creado con, Fecha de
   creación, ¿Modificado?) y una tabla con todos los datos.
5. El análisis se guarda en SQL Server. Si la base no está disponible, el programa sigue funcionando
   y lo avisa en la barra de abajo.

## Qué hay en cada carpeta

```text
Moder-Metadata/
├── pom.xml              proyecto padre: junta los 7 módulos
├── mvnw, mvnw.cmd       Maven Wrapper (Linux/Mac y Windows)
├── .mvn/wrapper/        qué versión de Maven usa el wrapper
├── Doxyfile             configuración de Doxygen
├── .github/             plantilla de los pull request
├── .env.example         plantilla de los datos de la base
├── config/              reglas del sistema adaptativo (adaptacion.json)
├── db/                  tablas de la base y script de podman
├── docs/                documentación, UML y reportes
├── plugin-api/          el contrato Java de las estrategias
├── domain/              leer archivos, detectar IA y crear la copia
├── adaptive-core/       Monitor, reglas, selector y motor
├── plugins-java/        las dos estrategias en Java
├── plugins-scala/       la estrategia en Scala
├── persistence/         JDBC: el historial en SQL Server
└── launcher/            el main y la ventana
```

## Los módulos

El proyecto está dividido en **módulos Maven**, como pide la consigna. Cada módulo es un subproyecto
con su propio `pom.xml`, su código en `src/main` y sus pruebas en `src/test`. Cada uno solo puede usar
los módulos que declara: así Maven obliga a respetar el diseño.

| Módulo | Qué tiene | Usa |
| --- | --- | --- |
| `plugin-api` | El contrato: `Estrategia`, `EstrategiaBase`, `Resultado`, `Contexto` | nadie |
| `domain` | Paquetes `analisis`, `ia` y `edicion` | nadie |
| `adaptive-core` | `Monitor`, `Regla`, `ConfiguracionAdaptativa`, `CargadorEstrategias`, `SelectorEstrategia`, `MotorAdaptativo` | `plugin-api` |
| `plugins-java` | `LecturaRapida` y `LecturaSegura` | `plugin-api`, `domain` |
| `plugins-scala` | `LecturaPrecisa`, escrita en Scala | `plugin-api`, `domain` |
| `persistence` | `ConexionSQL` y `HistorialDAO` | `domain` |
| `launcher` | `Main` y la ventana (`VentanaLote`) | todos |

El núcleo (`adaptive-core`) no puede nombrar a ninguna estrategia: si alguien escribiera
`new LecturaRapida()` ahí, no compilaría. Las estrategias se crean por su nombre con Reflection, y
`launcher` las recibe solo para ejecutarlas.

## El código, módulo por módulo

Dentro de cada módulo, el código está en carpetas (paquetes), una por responsabilidad.

### `plugin-api`: el contrato

- `Estrategia` es la interfaz que cumplen las tres estrategias, y `EstrategiaBase` su clase padre:
  cronometra cada análisis y atrapa los errores.
- `Resultado` (la "boleta" de cada análisis) y `Contexto` (la ficha con las medidas) son los datos
  que comparten las estrategias y el núcleo.

### `domain`: leer archivos, detectar IA y crear la copia

- **`analisis`**: lee los archivos.
  - `RegistroAnalizadores` mira la firma del archivo y elige el analizador: `AnalizadorPng`,
    `AnalizadorJpg`, `AnalizadorPDF` o `AnalizadorOffice`. Hay uno solo para Word, Excel y
    PowerPoint, porque los tres son un ZIP con archivos XML.
  - Todos heredan de `AnalizadorBase`, la clase abstracta con el código común, que implementa la
    interfaz `Analizador`.
  - `LectorExif`, `LectorXmp` y `LectorC2pa` leen bloques que aparecen en varios formatos; cada
    analizador usa los que necesita.
  - `ResumenOrigen` arma el resumen para personas: Creado con, Fecha de creación y ¿Modificado?
- **`ia`**: `DetectorIA` busca tres tipos de pistas de IA:
  - la marca oficial IPTC;
  - prompts guardados por Stable Diffusion, ComfyUI, InvokeAI o NovelAI;
  - nombres de generadores (Midjourney, DALL-E, Firefly...) en los campos donde firman los programas.

  Que no haya pistas no significa que el archivo sea real: la metadata se puede borrar.
- **`edicion`**: `EditorMetadatos` crea la copia sin rastros de IA. Cambia cada dato por otro del
  mismo largo y después comprueba que la copia se lea bien.

### `adaptive-core`: el sistema que cambia de estrategia mientras corre

- El `Monitor` mide la latencia media y la tasa de error de los últimos 5 archivos.
- El `SelectorEstrategia` decide con las reglas de `config/adaptacion.json`, que lee
  `ConfiguracionAdaptativa`.
- `CargadorEstrategias` crea las estrategias con Reflection a partir de su nombre en el JSON.
- El `MotorAdaptativo` conecta todo: medir, elegir, ejecutar y registrar.

### `plugins-java` y `plugins-scala`: las tres estrategias

| Estrategia | Módulo | Cuándo se usa | Qué hace |
| --- | --- | --- | --- |
| `LecturaPrecisa` | `plugins-scala` | Por defecto, cuando todo va bien | Análisis normal + huella SHA-256 + revisa que la extensión coincida con el contenido + probabilidad de IA |
| `LecturaRapida` | `plugins-java` | Si cada archivo tarda más de 100 ms | Solo el análisis normal |
| `LecturaSegura` | `plugins-java` | Si falla más del 5 % de los archivos | Revisa si el archivo está cortado y dice qué le falta |

`LecturaPrecisa` está escrita en Scala 3 y cumple el mismo contrato Java que las otras dos. Java la
crea por su nombre con Reflection, sin saber que está escrita en Scala.

### `persistence`: el historial en SQL Server

`ConexionSQL` lee los datos de conexión del `.env`, y `HistorialDAO` hace el CRUD con JDBC.

### `launcher`: el main y la ventana

`Main` abre la ventana (`VentanaLote`, hecha con Swing), que crea el `MotorAdaptativo` y guarda cada
análisis con `HistorialDAO`.

La explicación de cada clase, y de por qué existe, está en [docs/justificacion-clases.md](docs/justificacion-clases.md).

## Las demás carpetas

### `config/adaptacion.json`: las reglas del sistema adaptativo

| Campo | Qué significa |
| --- | --- |
| `ventana` | Cuántos archivos recientes mira el Monitor (5) |
| `minimoMuestras` | Cuántos archivos hay que medir antes de usar las reglas (3) |
| `porDefecto` | La estrategia que se usa si no se cumple ninguna regla: la de Scala |
| `reglas` | En orden: si falla más del 5 % de los archivos, la Segura; si cada archivo tarda más de 100 ms, la Rápida |

Cambiar un número no obliga a recompilar: basta con volver a abrir el programa.

### `db/`: la base de datos

`schema.sql` crea las tres tablas de la base `ModerMetadata`. Se puede ejecutar varias veces sin
romper nada.

| Tabla | Qué guarda |
| --- | --- |
| `Formato` | Los bytes de firma con los que se reconoce cada formato (PNG `89 50 4E 47`, JPG `FF D8 FF`, Office `50 4B 03 04`, PDF `25 50 44 46 2D`) |
| `Historial` | Un registro por archivo analizado: ruta original antes de modificarlo, firma leída, formato, tamaño, veredicto de IA, estrategia usada y por qué. Una copia queda enlazada con su original |
| `Metadatos` | Los datos leídos de cada archivo: grupo, clave y valor |

`podman-local.sh` crea esa base en tu computadora con podman (ver [Base de datos](#base-de-datos)).

### Pruebas (`src/test` de cada módulo)

- 21 pruebas JUnit 5, cada una en el módulo de la clase que prueba: los tres escenarios del sistema
  adaptativo, la Reflection, los lectores, el editor y la base de datos.
- Los 13 archivos de ejemplo están en `domain/src/test/resources/archivos`, y `domain` los comparte
  con los demás módulos. Son diminutos y hechos a propósito: por ejemplo, `ia.png` lleva un prompt de
  Stable Diffusion, `danado.jpg` está cortado y `renombrada.jpg` es un PNG con extensión `.jpg`. No
  tienen datos personales.

### `docs/`: documentación

- [architecture.md](docs/architecture.md): las decisiones técnicas y por qué se tomaron.
- [justificacion-clases.md](docs/justificacion-clases.md): por qué existe cada carpeta y cada clase.
- [diagrams/](docs/diagrams/clases.md): el UML de clases en tres partes. Se ve en GitHub con Mermaid
  y también está en imágenes PNG y SVG.
- [reportes/](docs/reportes/pruebas-y-cobertura.md): el último reporte de pruebas y de cobertura.

### Archivos de la raíz

- `pom.xml`: el proyecto padre. Lista los 7 módulos y fija lo que comparten: Java 21, Scala 3.3.7,
  las versiones de las librerías (el driver de SQL Server, Gson para leer el JSON y JUnit 5) y los
  plugins que ejecutan las pruebas (Surefire) y miden la cobertura (JaCoCo).
- `mvnw` y `mvnw.cmd`: el Maven Wrapper. Descargan la versión de Maven del proyecto (3.9.16) y
  compilan con ella, así no hace falta tener Maven instalado. `mvnw` es para Linux y Mac, `mvnw.cmd`
  para Windows.
- `Doxyfile`: la configuración de Doxygen, que genera una página web con la documentación del código
  a partir de sus comentarios.
- `.github/pull_request_template.md`: la plantilla de los pull request. Al abrir uno en GitHub, la
  descripción ya aparece con las secciones "Qué cambia", "Por qué", "Cómo se probó" y una lista para
  revisar antes de unirlo.
- `.env.example`: la plantilla de los datos de conexión. Se copia a `.env` y se rellena; el `.env`
  nunca se sube.
- `.gitignore`: lo que Git no debe subir.

## Cómo ejecutarlo

Necesitas JDK 21. La base de datos es opcional.

**Con IntelliJ IDEA:**

1. Abre la carpeta como proyecto Maven. Si ya la tenías abierta, recarga Maven: en la ventana Maven,
   "Reload All Maven Projects".
2. Ejecuta `org.proyecto.Main`, en `launcher/src/main/java`.
3. Arrastra archivos o carpetas a la ventana.

**Desde la terminal** (en Windows, `mvnw.cmd` en vez de `./mvnw`):

```bash
./mvnw clean install
```

```bash
./mvnw -pl launcher exec:java
```

El primer comando compila todo, pasa las pruebas y deja los módulos listos. El segundo abre el programa.

## Base de datos

### Opción 1: local con podman

1. Copia `.env.example` a `.env` y rellena `DB_USUARIO`, `DB_CONTRASENA` y `SA_CONTRASENA`.
2. Ejecuta `bash db/podman-local.sh`. El script:
   - crea el contenedor `moder-metadata-sqlserver` en el puerto 14330;
   - crea la base `ModerMetadata`, limitada a 512 MB de RAM;
   - crea el usuario que pusiste en `.env`;
   - crea las tablas.

   Se puede repetir sin romper nada.
3. Para probar la conexión, ejecuta `org.proyecto.persistencia.ConexionSQL` (en `persistence`) desde IntelliJ.

Después de reiniciar la computadora, la base se enciende con `podman start moder-metadata-sqlserver`.
Para liberar memoria cuando no la uses: `podman stop moder-metadata-sqlserver`.

### Opción 2: MonsterASP

En `.env`, cambia `DB_URL`, `DB_USUARIO` y `DB_CONTRASENA` por los datos del panel (hay un ejemplo
comentado en `.env.example`) y ejecuta `db/schema.sql` en esa base.

## Pruebas y cobertura

```bash
./mvnw clean verify
```

Ejecuta las 21 pruebas de todos los módulos (JUnit las cuenta como 31, porque tres se repiten con
varios archivos). JaCoCo junta la cobertura de todos los módulos en
`launcher/target/site/jacoco-aggregate/index.html`. Las pruebas de la base se saltan solas si la
base no está encendida. Como `target/` no se sube, el último reporte está copiado en
[docs/reportes](docs/reportes/pruebas-y-cobertura.md).

## Documentación del código (Doxygen)

Doxygen genera una página web con todas las clases, sus métodos y sus comentarios, y los diagramas
de herencia. Se instala una sola vez (en Fedora: `sudo dnf install doxygen graphviz`) y se ejecuta
en la raíz del proyecto:

```bash
doxygen Doxyfile
```

El resultado queda en `docs/doxygen/html/index.html`.

## Lo que no se sube a GitHub

`.env` (contraseñas), las carpetas `target/` (las genera Maven), `.idea/` (configuración de IntelliJ),
los archivos de SQL Server (`.mdf`, `.ldf`, `.bak`) y los archivos personales de prueba y de estudio.

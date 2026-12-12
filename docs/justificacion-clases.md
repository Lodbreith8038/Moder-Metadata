# Justificación de clases — Moder-Metadata

Programación Orientada a Objetos (POO). Aquí se explica por qué existe cada carpeta y cada clase
del proyecto. Las decisiones técnicas más grandes (base de datos, JSON, Reflection, pruebas) están
detalladas en [architecture.md](architecture.md).

## 1. Qué hace el proyecto

Moder-Metadata es una aplicación de escritorio en Java inspirada en ExifTool. Analiza archivos PNG,
JPG, PDF y de Office (Word, Excel y PowerPoint) y muestra la metadata que guardan por dentro: con qué
programa o cámara se crearon, fechas, autor, tamaño y otros datos. No usa ExifTool ni librerías de
metadata: todo se lee directamente en Java.

Para saber qué es cada archivo no se fía del nombre ni de la extensión: lee sus primeros bytes, que
son la "firma" de cada formato (todo PNG empieza con `89 50 4E 47`). Después busca dentro del archivo
los bloques donde se guarda la metadata: EXIF, XMP, C2PA, el diccionario de un PDF o los XML de Office.

Además:

- busca rastros de que el archivo se hizo con IA (prompts, nombres de generadores, marcas oficiales);
- mientras corre, elige la forma de leer cada archivo según cómo fueron los anteriores (sistema adaptativo);
- guarda un historial en SQL Server;
- puede crear una copia del archivo sin los rastros de IA, sin tocar el original.

## 2. Cómo está organizado

Dividimos el programa en carpetas (paquetes), una por responsabilidad. Así cada clase tiene un solo
trabajo y, si hay que cambiar algo, se sabe dónde tocar.

| Carpeta (paquete) | Módulo | Qué hace | Clases |
| --- | --- | --- | --- |
| `analisis` | `domain` | Leer los archivos y sacar su metadata | `Analizador`, `AnalizadorBase`, `AnalizadorPng`, `AnalizadorJpg`, `AnalizadorPDF`, `AnalizadorOffice`, `LectorExif`, `LectorXmp`, `LectorC2pa`, `RegistroAnalizadores`, `Metadato`, `ResultadoAnalisis`, `ResumenOrigen` |
| `ia` | `domain` | Detectar rastros de IA en esa metadata | `DetectorIA`, `VeredictoIA` |
| `adaptacion` | `plugin-api` (el contrato) y `adaptive-core` (el núcleo) | Medir cómo va el análisis y elegir la estrategia | Contrato: `Estrategia`, `EstrategiaBase`, `Resultado`, `Contexto`. Núcleo: `Monitor`, `Regla`, `ConfiguracionAdaptativa`, `CargadorEstrategias`, `SelectorEstrategia`, `MotorAdaptativo` |
| `estrategias` | `plugins-java` y `plugins-scala` | Las tres formas de leer un archivo: dos en Java y una en Scala | `LecturaRapida`, `LecturaSegura` (Java); `LecturaPrecisa` (Scala) |
| `edicion` | `domain` | Crear la copia sin rastros de IA | `EditorMetadatos` |
| `persistencia` | `persistence` | Guardar el historial en SQL Server | `ConexionSQL`, `HistorialDAO` |
| `ui` y `Main` | `launcher` | La ventana | `VentanaLote`, `Main` |

`analisis` e `ia` no conocen al resto del programa. `estrategias` usa `analisis`, y `adaptacion` solo
conoce el contrato `Estrategia`. La ventana junta todo. La persistencia va aparte: guardar no es
necesario para analizar, y si la base no está disponible el programa sigue funcionando.

Además, el proyecto está dividido en **módulos Maven**, como pide la consigna. Cada módulo es un
subproyecto con su propio `pom.xml`, y solo puede usar los módulos que declara. Así Maven obliga a
respetar ese orden: el núcleo (`adaptive-core`) no puede nombrar a ninguna estrategia, y la ventana
(`launcher`) recibe las estrategias solo al ejecutar. El detalle está en [architecture.md](architecture.md).

## 3. Carpeta `analisis` (módulo `domain`): leer los archivos

### `Analizador` (interfaz) y `AnalizadorBase` (clase abstracta)

- `Analizador` es el contrato de todo lector de formato: `formato()` da su nombre ("PNG"),
  `reconoce(cabecera)` dice si los primeros bytes son su firma y `analizar(archivo)` devuelve la
  lista de metadatos.
- `AnalizadorBase` implementa ese contrato con lo que todos hacen igual:
  - compara la firma;
  - el método `analizar()`, que es `final` para que ningún hijo se salte los pasos;
  - utilidades para leer bytes (`leerEntero`, `buscarCero`, `descomprimir`).

  Cada hijo solo escribe su `firma()` y su `leerContenido()`.
- **Por qué las dos.** La interfaz permite que `RegistroAnalizadores` trate igual a todos los
  lectores, guardados en una sola `List<Analizador>` (**polimorfismo**). La clase abstracta evita
  repetir el mismo código en cada lector (**herencia útil**, patrón *Template Method*).

### Los cuatro analizadores

- `AnalizadorPng`, `AnalizadorJpg`, `AnalizadorPDF` y `AnalizadorOffice` heredan de `AnalizadorBase`.
  Cada uno sabe cómo está hecho por dentro su formato:
  - el PNG va por bloques ("chunks");
  - el JPG, por segmentos;
  - el PDF es texto con diccionarios;
  - el Office es un ZIP con archivos XML.
- Word, Excel y PowerPoint usan **un solo** analizador por dos razones. Los tres son un ZIP con las
  mismas partes (`docProps/core.xml` y `docProps/app.xml`). Además empiezan con la misma firma
  (`50 4B 03 04`, la de cualquier ZIP), así que por la firma no se podrían distinguir. El tipo se
  saca de la carpeta interna: `word/`, `xl/` o `ppt/`.

### `LectorExif`, `LectorXmp` y `LectorC2pa`

- Leen bloques de metadata que aparecen en **varios** formatos:
  - EXIF (cámara, fechas, GPS): en PNG y JPG.
  - XMP (el XML de Adobe): en PNG, JPG, PDF y Office.
  - C2PA (el "certificado de origen" que ponen OpenAI, Adobe o Google): en PNG y JPG.
- **Por qué clases aparte y no dentro del padre.** Si estuvieran en `AnalizadorBase`, el PDF y el
  Office heredarían el código de EXIF y C2PA, que nunca usan. Así cada analizador **usa** el lector
  que necesita: composición en vez de herencia.
- **Por qué no son interfaces ni clases padre.** No son un contrato ni un tipo de analizador. Son
  herramientas con el código ya escrito, que reciben bytes y devuelven metadatos. Por eso:
  - son `final`: nadie hereda de ellas;
  - tienen el constructor privado;
  - sus métodos son `static`: se usan sin crear objetos.

### `RegistroAnalizadores`

- Es la puerta de entrada del análisis. Cuando recibe un archivo:
  1. apunta los datos del sistema operativo: nombre, carpeta, tamaño y fechas;
  2. lee los primeros 16 bytes y pregunta a cada analizador si reconoce esa firma;
  3. le pide al elegido la metadata;
  4. le pasa todo a `DetectorIA` y devuelve un `ResultadoAnalisis`.
- **Elige por la firma, no por la extensión.** Un `.jpg` renombrado a `.png` se lee como lo que
  realmente es.
- **Nunca lanza excepciones.** Si el archivo está dañado, el error va dentro del resultado y el lote
  sigue (`try/catch`). Por eso un archivo malo no cierra el programa.
- Lo usan las tres estrategias y el editor.

### `Metadato` y `ResultadoAnalisis` (records)

- `Metadato` es una fila de la tabla: grupo (de dónde sale el dato), clave y valor.
- `ResultadoAnalisis` es todo lo que se sabe de un archivo: el formato, la lista de metadatos, el
  veredicto de IA y el error, si lo hubo.
- **Por qué `record`.** Son datos que solo se leen. Java escribe solo el constructor, los métodos para
  leer cada dato, `equals` y `toString`, y nadie puede cambiarlos por error (**encapsulamiento**).

### `ResumenOrigen`

- Arma las filas de arriba de la tabla, pensadas para personas: **Creado con**, **Fecha de creación**
  y **¿Modificado?**.
- Para **Creado con** busca en un orden fijo: primero el programa de IA (si dejó un prompt), después
  la aplicación de Office, el programa del PDF, la cámara y, al final, el software de edición.
- Para **¿Modificado?** compara la fecha de creación con la de la última modificación que guarda el
  propio archivo. Si son distintas, dice con qué programa se modificó.
- **Por qué con datos internos y no con las fechas del sistema.** Las fechas del sistema cambian cada
  vez que el archivo se copia o se descarga. Solo se usan si el archivo no guarda ninguna, y entonces
  se toma la más antigua.

## 4. Carpeta `ia` (módulo `domain`): detectar rastros de IA

### `DetectorIA`

Revisa la metadata ya leída y busca tres tipos de pistas:

1. **La marca oficial IPTC** (`DigitalSourceType`). La ponen los propios generadores (Adobe, Google,
   OpenAI) para declarar "generada por IA" o "editada con IA".
2. **Prompts guardados.** Stable Diffusion, ComfyUI, InvokeAI y NovelAI guardan dentro del PNG el
   texto y los parámetros con los que se generó la imagen (por ejemplo `Steps:`).
3. **El nombre de un generador** (Midjourney, DALL-E, ChatGPT, Firefly, Flux...) escrito en un campo
   donde los programas firman: `Software`, `CreatorTool`, `Creator`, `Producer`, `Application`...

- La lista de generadores es una expresión regular (`Pattern`) que no distingue mayúsculas de
  minúsculas. Usa `\b` (límite de palabra) para no confundir, por ejemplo, "influx" con "flux".
- Palabras como *software*, *creatortool* o *producer* no se buscan dentro de los prompts: son los
  **nombres de los campos** donde se mira si aparece un generador.
- Además de las pistas, guarda **qué metadatos** las provocaron (`sospechosos`). El editor los usa
  para saber qué borrar.

### `VeredictoIA` (record)

- Guarda las pistas encontradas, como frases para la persona, y los metadatos sospechosos.
- Que no haya pistas **no** significa que el archivo sea real: solo que su metadata no dice nada,
  porque se puede borrar.

## 5. Carpeta `adaptacion` (módulos `plugin-api` y `adaptive-core`): el sistema que cambia de estrategia mientras corre

Es la parte que pide la consigna: el programa mide cómo va, y una regla decide qué implementación usar
con el siguiente archivo.

**Al abrir el programa (una sola vez):**

1. `VentanaLote` llama a `ConfiguracionAdaptativa.cargar()`, que lee `config/adaptacion.json` con Gson.
2. Con esos datos crea el `MotorAdaptativo`, que a su vez crea su `Monitor` y su `SelectorEstrategia`.
3. El selector crea las tres estrategias con **Reflection** (`CargadorEstrategias`), a partir de los
   nombres de clase escritos en el JSON.

**Por cada archivo (`MotorAdaptativo.procesar`):**

1. **Medir:** el `Monitor` entrega la ficha `Contexto` con lo que pasó en los últimos archivos.
2. **Elegir:** el `SelectorEstrategia` compara esa ficha con las reglas del JSON y elige la estrategia.
3. **Ejecutar:** la estrategia elegida analiza el archivo.
4. **Registrar:** el resultado vuelve al `Monitor`, así la decisión del siguiente archivo ya lo tiene en cuenta.

| Clase | Qué es | Por qué existe |
| --- | --- | --- |
| `Estrategia` | Interfaz: el contrato de las 3 estrategias | El núcleo solo conoce este contrato, nunca una clase concreta. Se puede cambiar de implementación, Java o Scala, sin tocar nada más (**polimorfismo**) |
| `EstrategiaBase` | Clase abstracta, padre de las 3 | Cronometra cada análisis y atrapa los errores en un solo sitio. Cada hija solo escribe `procesar()` |
| `Resultado` | Record: la "boleta" de cada análisis | Lleva lo que necesita el Monitor: quién lo hizo, cuánto tardó y si falló |
| `Contexto` | Record: la ficha con las medidas | Latencia media, tasa de error y de cuántos archivos salen. Con ella deciden las reglas |
| `Monitor` | Mide | Recuerda los últimos resultados en una fila (`ArrayDeque`) y calcula promedios con streams. No decide nada |
| `Regla` | Record: una regla del JSON | "Si esta métrica pasa de este umbral, usa esta estrategia". Al crearse revisa que esté bien escrita |
| `ConfiguracionAdaptativa` | Record: el JSON convertido en objeto | Los umbrales y las clases quedan fuera del código: se cambian sin recompilar, lo que sirve para el cambio en vivo |
| `CargadorEstrategias` | Crea objetos con Reflection | Descubre la clase por su nombre, valida que cumpla el contrato y la construye. Así el núcleo nunca escribe `new LecturaRapida()` |
| `SelectorEstrategia` | Decide | Con pocas medidas usa la estrategia por defecto; si no, la de la primera regla que se cumpla |
| `MotorAdaptativo` | Conecta todo | Hace los 4 pasos de cada archivo. El Monitor y las estrategias nunca se llaman entre sí |

### Las métricas y la ventana de 5 archivos

- **Latencia media:** cuántos milisegundos tardó cada archivo, en promedio.
- **Tasa de error:** qué parte de los archivos falló. Si falla 1 de 5, es 0.2, o sea 20 %.
- **Por qué solo los últimos 5 (la "ventana").** Para medir lo que pasa *ahora*. Si recordara todos
  los archivos, un error de hace cien archivos seguiría pesando. Con 5, cuando pasan los archivos
  dañados, la tasa vuelve a 0 y el sistema regresa solo a la normalidad.
- **Por qué se esperan 3 archivos antes de usar las reglas (`minimoMuestras`).** Con 1 o 2 datos un
  promedio no dice nada. El primer archivo siempre tarda más, porque Java está cargando sus clases, y
  con un solo archivo roto el error sería del 100 %. Mientras tanto se usa la estrategia por defecto.

## 6. Carpeta `estrategias` (módulos `plugins-java` y `plugins-scala`): tres formas de leer un archivo

Las tres cumplen el **mismo contrato** (`Estrategia`) y heredan de `EstrategiaBase`. Por dentro, las
tres usan `RegistroAnalizadores`: lo que cambia es lo que agrega cada una.

| Estrategia | Lenguaje | Cuándo se usa (reglas del JSON) | Qué hace |
| --- | --- | --- | --- |
| `LecturaPrecisa` | **Scala** | **Por defecto**: cuando todo va bien y en los primeros archivos | Análisis normal + huella SHA-256 + comprueba que la extensión coincida con el contenido + probabilidad de IA |
| `LecturaRapida` | Java | Cuando la latencia media pasa de **100 ms** (archivos muy pesados) | Solo el análisis normal: lee los bloques de metadata y se salta los píxeles y las páginas |
| `LecturaSegura` | Java | Cuando falla más del **5 %** de los últimos archivos | Comprueba que el archivo se pueda leer y no esté vacío; después revisa que tenga la marca de cierre de su formato y dice qué le falta |

- **`LecturaPrecisa`** es la más lenta, porque para calcular la huella lee el archivo entero.
- **`LecturaRapida`** no recorre el archivo entero, así que su tiempo casi no depende del tamaño. Es
  la clase más pequeña porque solo hace lo esencial.
- **`LecturaSegura`** no es la que evita que el programa se cierre con un archivo roto: eso lo
  garantiza el `try/catch` de `EstrategiaBase` y de `RegistroAnalizadores`, en las tres estrategias.
  Lo que ella agrega es la **explicación**, por ejemplo "Incompleto: falta la marca final FF D9" en un
  JPG cortado.
- **Por qué la precisa está en Scala.** La probabilidad de IA y la comprobación de la extensión son
  decisiones del tipo "si el dato tiene esta forma, entonces…". En Scala eso se escribe con *pattern
  matching* (`match` / `case`), más claro que una cadena de `if`. La clase hereda de una clase Java, y
  Java la crea por su nombre con Reflection sin saber que está escrita en Scala.

## 7. Carpeta `edicion` (módulo `domain`): la copia sin rastros de IA

### `EditorMetadatos`

- Crea una **copia** en la que los metadatos sospechosos (los que marcó `DetectorIA`) se cambian por
  caracteres aleatorios. El original nunca se toca.
- **Truco principal:** cada texto se cambia por otro **del mismo largo**. Así nada se mueve de sitio
  dentro del archivo y no hace falta reconstruir el formato.
  - El PNG necesita un paso más: recalcular el CRC (la suma de control) de cada bloque cambiado.
  - El Office se reescribe, porque sus XML van comprimidos dentro del ZIP.
- Después **verifica la copia**:
  - que se lea sin errores y siga siendo del mismo formato;
  - que ya no tenga pistas de IA;
  - en imágenes, que los píxeles sean idénticos.

  Si algo falla, borra la copia y explica por qué.
- No modifica archivos sin rastros de IA ni archivos dañados.

## 8. Carpeta `persistencia` (módulo `persistence`): el historial en SQL Server

- `ConexionSQL` lee los datos de conexión del archivo `.env`, que **no se sube a GitHub**. En el
  repositorio solo está `.env.example`, con los campos vacíos.
- `HistorialDAO` hace el **CRUD** con JDBC: guardar un análisis, listar, consultar sus metadatos,
  actualizar la ruta y borrar.
  - Cada análisis se guarda en una transacción: o se guarda completo, o no se guarda nada.
  - Los metadatos se envían por lotes (*batch*).
  - Todas las consultas usan `PreparedStatement`, que evita la inyección SQL.
- Guarda la ruta original y la metadata **antes** de modificar un archivo. La copia queda **enlazada**
  con su original: así se conserva el antes y el después.
- **Por qué es una carpeta aparte.** Guardar no es necesario para analizar. Si la base no está
  disponible, el programa sigue funcionando y lo avisa en la barra de abajo.

## 9. `ui` y `Main` (módulo `launcher`): la ventana

- `Main` abre la ventana.
- `VentanaLote` (Swing):
  - recibe archivos o carpetas con un botón o arrastrándolos;
  - los analiza en segundo plano (`SwingWorker`), para que la ventana no se congele;
  - muestra la lista a la izquierda y la tabla de metadatos a la derecha;
  - tiene el botón "Quitar rastros de IA".
- Es la que crea el `MotorAdaptativo` y la que guarda cada análisis con `HistorialDAO`.

## 10. Resumen: dónde se usa cada concepto

| Concepto | Dónde |
| --- | --- |
| Encapsulamiento | Atributos `private`; records que no se pueden modificar (`Metadato`, `Contexto`, `Resultado`...) |
| Herencia | `AnalizadorBase` → 4 analizadores; `EstrategiaBase` → 3 estrategias (una en Scala); `VentanaLote` hereda de `JFrame` |
| Clase abstracta | `AnalizadorBase`, `EstrategiaBase` |
| Interfaces | `Analizador`, `Estrategia` |
| Polimorfismo | `RegistroAnalizadores` y `SelectorEstrategia` tratan igual a todos los analizadores y a todas las estrategias |
| Composición | `MotorAdaptativo` tiene su `Monitor` y su `SelectorEstrategia`; cada estrategia tiene su `RegistroAnalizadores` |
| Colecciones | `List`, `Map`, `Set` y `ArrayDeque` (la ventana del Monitor) |
| Genéricos | `Estrategia<E, S>`, `Monitor<S>`, `MotorAdaptativo<E, S>` |
| Streams y lambdas | Los promedios del `Monitor`, `clasesUsadas()`, la pregunta `esFallo` (un `Predicate`) |
| Reflection | `CargadorEstrategias` |
| JDBC | `ConexionSQL`, `HistorialDAO` |
| Java y Scala en la misma JVM | `LecturaPrecisa` (Scala) cumple el contrato Java `Estrategia` |
| Módulos | 7 módulos Maven con un `pom.xml` padre; el núcleo no puede nombrar las estrategias |

# Diagramas de clases (UML)

Diagramas del código actual, divididos en tres partes para que se puedan leer.
Se ven dibujados en GitHub y en la vista previa de Markdown de IntelliJ (Mermaid).

Los mismos diagramas exportados como imagen, en esta carpeta:

| Diagrama | Imagen (PNG) | Vectorial (SVG) |
| --- | --- | --- |
| 1. Lectura de archivos | `uml-1-lectura-archivos.png` | `uml-1-lectura-archivos.svg` |
| 2. Sistema adaptativo | `uml-2-sistema-adaptativo.png` | `uml-2-sistema-adaptativo.svg` |
| 3. Ventana, base de datos y edición | `uml-3-ventana-base-edicion.png` | `uml-3-ventana-base-edicion.svg` |

Cómo leer las flechas:

| Flecha | Significa | Ejemplo |
| --- | --- | --- |
| `<\|..` (punteada, punta hueca) | implementa una interfaz | `AnalizadorBase` implementa `Analizador` |
| `<\|--` (continua, punta hueca) | hereda de una clase | `AnalizadorPng` hereda de `AnalizadorBase` |
| `*--` (rombo relleno) | composición: lo crea y le pertenece | `MotorAdaptativo` tiene su `Monitor` |
| `o--` (rombo vacío) | agregación: lo tiene, pero existe aparte | `SelectorEstrategia` guarda las estrategias |
| `..>` (punteada) | dependencia: lo usa o lo crea | `DetectorIA` crea un `VeredictoIA` |

Símbolos de los miembros: `+` público, `-` privado, `#` protegido, `*` abstracto, `$` estático.

## 1. Lectura de archivos (paquetes `analisis` e `ia`)

```mermaid
classDiagram
    direction TB

    class Analizador {
        <<interface>>
        +formato() String
        +reconoce(byte[] cabecera) boolean
        +analizar(File archivo) List~Metadato~
    }
    class AnalizadorBase {
        <<abstract>>
        #firma() byte[]*
        #leerContenido(File archivo, List~Metadato~ datos) void*
        +reconoce(byte[] cabecera) boolean
        +analizar(File archivo) List~Metadato~
        #leerEntero(byte[] c, int pos) int$
        #buscarCero(byte[] c, int desde) int$
        #descomprimir(byte[] datos, int maximo) byte[]$
    }
    class AnalizadorPng {
        +formato() String
        #firma() byte[]
        #leerContenido(File archivo, List~Metadato~ datos) void
    }
    class AnalizadorJpg {
        +formato() String
        #firma() byte[]
        #leerContenido(File archivo, List~Metadato~ datos) void
    }
    class AnalizadorPDF {
        +formato() String
        #firma() byte[]
        #leerContenido(File archivo, List~Metadato~ datos) void
        -agregarObjetosComprimidos(String pdf) String$
        -buscarObjetoReferido(String pdf, String donde, String clave) String$
    }
    class AnalizadorOffice {
        +formato() String
        #firma() byte[]
        #leerContenido(File archivo, List~Metadato~ datos) void
        -leerTextoInterno(ZipFile zip, String ruta) String$
    }
    class LectorExif {
        ~leer(byte[] c, int inicio, List~Metadato~ datos) void$
    }
    class LectorXmp {
        ~leer(String xml, List~Metadato~ datos, String grupo) void$
    }
    class LectorC2pa {
        ~leer(byte[] c, List~Metadato~ datos) void$
    }
    class RegistroAnalizadores {
        -List~Analizador~ analizadores
        -DetectorIA detector
        +registrar(Analizador a) void
        +analizar(File archivo) ResultadoAnalisis
        -buscar(byte[] cabecera) Analizador
        -datosDelSistema(File archivo) List~Metadato~$
    }
    class Metadato {
        <<record>>
        +grupo String
        +clave String
        +valor String
    }
    class ResultadoAnalisis {
        <<record>>
        +archivo File
        +formato String
        +metadatos List~Metadato~
        +veredicto VeredictoIA
        +error String
        +tieneError() boolean
        +conDatosExtra(List~Metadato~ extra) ResultadoAnalisis
    }
    class ResumenOrigen {
        <<record>>
        +creadoCon String
        +fechaCreacion String
        +modificado boolean
        +modificadoCon String
        +de(List~Metadato~ datos) ResumenOrigen$
    }
    class DetectorIA {
        +evaluar(List~Metadato~ datos) VeredictoIA
        -revisar(Metadato m, List~String~ pistas) void
    }
    class VeredictoIA {
        <<record>>
        +pistas List~String~
        +sospechosos List~Metadato~
        +sinEvidencia() VeredictoIA$
        +hayEvidencia() boolean
    }

    Analizador <|.. AnalizadorBase
    AnalizadorBase <|-- AnalizadorPng
    AnalizadorBase <|-- AnalizadorJpg
    AnalizadorBase <|-- AnalizadorPDF
    AnalizadorBase <|-- AnalizadorOffice
    AnalizadorPng ..> LectorExif
    AnalizadorPng ..> LectorXmp
    AnalizadorPng ..> LectorC2pa
    AnalizadorJpg ..> LectorExif
    AnalizadorJpg ..> LectorXmp
    AnalizadorJpg ..> LectorC2pa
    AnalizadorPDF ..> LectorXmp
    AnalizadorOffice ..> LectorXmp
    RegistroAnalizadores o-- "4" Analizador : lectores
    RegistroAnalizadores *-- DetectorIA
    RegistroAnalizadores ..> ResultadoAnalisis : crea
    ResultadoAnalisis "1" *-- "*" Metadato
    ResultadoAnalisis *-- VeredictoIA
    DetectorIA ..> VeredictoIA : crea
    ResumenOrigen ..> Metadato : lee
```

## 2. Sistema adaptativo (paquetes `adaptacion` y `estrategias`)

`E` es el tipo de entrada (`File`) y `S` el de salida (`ResultadoAnalisis`).

```mermaid
classDiagram
    direction TB

    class Estrategia {
        <<interface>>
        +id() String
        +soporta(Contexto c) boolean
        +ejecutar(E entrada) Resultado~S~
    }
    class EstrategiaBase {
        <<abstract>>
        #procesar(E entrada) S*
        +ejecutar(E entrada) Resultado~S~
    }
    class LecturaRapida {
        -RegistroAnalizadores registro
        +id() String
        #procesar(File archivo) ResultadoAnalisis
    }
    class LecturaSegura {
        -RegistroAnalizadores registro
        +id() String
        #procesar(File archivo) ResultadoAnalisis
        -revisarCierre(File archivo, String formato) String$
    }
    class LecturaPrecisa {
        <<Scala>>
        -RegistroAnalizadores registro
        +id() String
        #procesar(File archivo) ResultadoAnalisis
        -huella(File archivo) String
        -revisarExtension(String nombre, String formato) String
        -probabilidadIA(List~String~ pistas) String
    }
    class Resultado~S~ {
        <<record>>
        +valor S
        +estrategia String
        +duracionMs long
        +error String
        +tieneError() boolean
    }
    class Contexto {
        <<record>>
        +latenciaMediaMs double
        +tasaError double
        +muestras int
        +inicial() Contexto$
        +porcentajeError() double
    }
    class Monitor~S~ {
        -int ventana
        -Predicate esFallo
        +registrar(Resultado~S~ r) void
        +contexto() Contexto
        +reiniciar() void
    }
    class Regla {
        <<record>>
        +metrica String
        +umbral double
        +estrategia String
        +motivo String
        +seCumple(Contexto c) boolean
    }
    class ConfiguracionAdaptativa {
        <<record>>
        +ventana int
        +minimoMuestras int
        +porDefecto String
        +reglas List~Regla~
        +cargar() ConfiguracionAdaptativa$
        +clasesUsadas() List~String~
    }
    class CargadorEstrategias {
        +crear(String nombreClase) Estrategia$
    }
    class SelectorEstrategia {
        -Map estrategias
        +elegir(Contexto c) Decision
    }
    class Decision {
        <<record>>
        +estrategia Estrategia
        +motivo String
    }
    class MotorAdaptativo {
        +procesar(E entrada) Paso
        +reiniciar() void
    }
    class Paso {
        <<record>>
        +resultado Resultado
        +motivo String
        +contexto Contexto
    }
    class RegistroAnalizadores

    Estrategia <|.. EstrategiaBase
    EstrategiaBase <|-- LecturaRapida
    EstrategiaBase <|-- LecturaSegura
    EstrategiaBase <|-- LecturaPrecisa
    LecturaRapida *-- RegistroAnalizadores
    LecturaSegura *-- RegistroAnalizadores
    LecturaPrecisa *-- RegistroAnalizadores
    Estrategia ..> Resultado : devuelve
    MotorAdaptativo *-- Monitor
    MotorAdaptativo *-- SelectorEstrategia
    MotorAdaptativo ..> Paso : crea
    Monitor o-- "0..ventana" Resultado : recuerda
    Monitor ..> Contexto : calcula
    SelectorEstrategia --> ConfiguracionAdaptativa
    SelectorEstrategia ..> CargadorEstrategias : Reflection
    SelectorEstrategia o-- "3" Estrategia
    SelectorEstrategia ..> Decision : crea
    ConfiguracionAdaptativa "1" *-- "*" Regla
    Regla ..> Contexto : evalúa
    CargadorEstrategias ..> Estrategia : crea
```

## 3. Ventana, base de datos y edición (paquetes `ui`, `persistencia` y `edicion`)

```mermaid
classDiagram
    direction TB

    class JFrame
    class Main {
        +main(String[] args) void$
    }
    class VentanaLote {
        -MotorAdaptativo motor
        -HistorialDAO historial
        -RegistroAnalizadores registro
        ~agregar(List~File~ entradas) void
        -analizarYGuardar(File f) Analizado
        -mostrar(ResultadoAnalisis r) void
        -filasDeResumen(ResultadoAnalisis r) List~Metadato~$
        -quitarRastrosDeIA() void
        -limpiar() void
        -crearMotor() MotorAdaptativo
    }
    class Analizado {
        <<record>>
        +resultado ResultadoAnalisis
        +estrategia String
        +motivo String
        +idBase Integer
    }
    class FilaLote {
        +getListCellRendererComponent() Component
    }
    class RecibirArchivos {
        +canImport(TransferSupport s) boolean
        +importData(TransferSupport s) boolean
    }
    class HistorialDAO {
        +guardar(ResultadoAnalisis r, String estrategia, String motivo, long ms, Integer idOrigen) int
        +listar(int maximo) List~Registro~
        +metadatosDe(int idHistorial) List~Metadato~
        +actualizarRuta(int idHistorial, String nuevaRuta) boolean
        +borrar(int idHistorial) boolean
    }
    class Registro {
        <<record>>
        +id int
        +nombre String
        +rutaOriginal String
        +estrategia String
        +motivo String
        +idOrigen Integer
    }
    class ConexionSQL {
        +conectar() Connection$
        -leerConfiguracion() Properties$
    }
    class EditorMetadatos {
        +quitarRastrosDeIA(ResultadoAnalisis r) File$
        -sobrescribirBytes(File original, File copia, String formato, List~Metadato~ s) void$
        -reescribirOffice(File original, File copia, List~Metadato~ s) void$
        -verificar(File original, File copia, String formato) void$
    }
    class Zona {
        <<record>>
        +inicio int
        +fin int
    }
    class MotorAdaptativo
    class RegistroAnalizadores
    class ResumenOrigen
    class VeredictoIA

    JFrame <|-- VentanaLote
    Main ..> VentanaLote : abre
    VentanaLote *-- MotorAdaptativo
    VentanaLote *-- HistorialDAO
    VentanaLote *-- RegistroAnalizadores : respaldo
    VentanaLote *-- FilaLote
    VentanaLote *-- RecibirArchivos
    VentanaLote ..> Analizado : crea
    VentanaLote ..> ResumenOrigen : usa
    VentanaLote ..> EditorMetadatos : botón
    HistorialDAO ..> ConexionSQL : conecta
    HistorialDAO ..> Registro : crea
    EditorMetadatos ..> RegistroAnalizadores : verifica la copia
    EditorMetadatos ..> VeredictoIA : lee sospechosos
    EditorMetadatos ..> Zona
```

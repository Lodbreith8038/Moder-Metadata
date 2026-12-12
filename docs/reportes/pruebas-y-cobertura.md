# Reporte de pruebas y cobertura

Generado con `./mvnw clean verify` el 11/12/2026, con la base de datos encendida.

## Resultado

**31 pruebas ejecutadas · 0 fallos · 0 errores · 0 saltadas · BUILD SUCCESS**

Son 21 métodos de prueba; JUnit cuenta 31 porque tres se repiten con varios archivos de ejemplo.

| Módulo | Clase de prueba | Qué prueba | Pruebas | Fallos | Tiempo |
|---|---|---|---|---|---|
| `domain` | `AnalizadoresTest` | Los lectores: formato por la firma y pistas de IA | 12 | 0 | 0.18 s |
| `domain` | `ResumenOrigenTest` | Creado con, fecha y ¿modificado? | 2 | 0 | 0.01 s |
| `domain` | `EditorMetadatosTest` | El botón «Quitar rastros de IA» | 4 | 0 | 0.09 s |
| `plugins-java` | `EstrategiasTest` | Las 3 estrategias (Java y Scala) cumplen el mismo contrato | 2 | 0 | 0.29 s |
| `adaptive-core` | `MonitorTest` | Las métricas: latencia media, tasa de error y la ventana | 2 | 0 | 0.01 s |
| `adaptive-core` | `CargadorEstrategiasTest` | Reflection: crear las estrategias por su nombre y rechazar clases inválidas | 3 | 0 | 0.25 s |
| `adaptive-core` | `SelectorEstrategiaTest` | Los tres escenarios de la consigna | 3 | 0 | 0.00 s |
| `adaptive-core` | `MotorAdaptativoTest` | El ciclo completo: con archivos dañados cambia solo a la segura | 1 | 0 | 0.14 s |
| `persistence` | `HistorialDAOTest` | La base de datos: CRUD y enlace entre el antes y el después | 2 | 0 | 0.93 s |

## Cobertura (JaCoCo, todos los módulos juntos)

Qué parte del código se ejecuta durante las pruebas.

| Módulo | Paquete | Líneas probadas | Cobertura |
|---|---|---|---|
| `plugins-scala` | `estrategias` | 36 de 38 | 95 % |
| `plugins-java` | `estrategias` | 23 de 25 | 92 % |
| `domain` | `edicion` | 116 de 127 | 91 % |
| `domain` | `ia` | 33 de 39 | 85 % |
| `adaptive-core` | `adaptacion` | 81 de 96 | 84 % |
| `plugin-api` | `adaptacion` | 11 de 14 | 79 % |
| `persistence` | `persistencia` | 94 de 121 | 78 % |
| `domain` | `analisis` | 367 de 605 | 61 % |
| **Total** | | **761 de 1065** | **71 %** |

El módulo `launcher` (el `Main` y la ventana) no entra en el informe: una ventana Swing no tiene pruebas automáticas, se prueba a mano abriendo el programa.

El detalle línea por línea está en [`cobertura/index.html`](cobertura/index.html): se abre en el navegador después de descargar el repositorio.

package org.proyecto.estrategias

import org.proyecto.adaptacion.EstrategiaBase
import org.proyecto.analisis.{Metadato, RegistroAnalizadores, ResultadoAnalisis}

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import java.util.HexFormat
import scala.jdk.CollectionConverters.*
import scala.util.Using

/**
 * Estrategia Scala C: prioriza la precisión.
 *
 * Hace el análisis normal y además:
 *   - calcula la huella SHA-256 del archivo (identifica el contenido exacto),
 *   - comprueba que la extensión coincida con el contenido real (detecta archivos renombrados),
 *   - convierte las pistas de IA en una probabilidad.
 * Para la huella hay que leer el archivo entero, por eso es la más lenta.
 * El sistema la usa cuando todo va bien (rápido y sin errores).
 *
 * Hereda de EstrategiaBase, que es una clase Java: el núcleo la usa igual que a las otras dos.
 */
class LecturaPrecisa extends EstrategiaBase[File, ResultadoAnalisis]:

  private val Grupo = "Precisión"
  private val registro = new RegistroAnalizadores()

  // Extensión del nombre -> formato que debería tener el contenido
  private val formatoEsperado = Map(
    "png" -> "PNG", "jpg" -> "JPG", "jpeg" -> "JPG", "pdf" -> "PDF",
    "docx" -> "OFFICE", "xlsx" -> "OFFICE", "pptx" -> "OFFICE")

  override def id(): String = "precisa"

  override protected def procesar(archivo: File): ResultadoAnalisis =
    val resultado = registro.analizar(archivo)
    val pistas = resultado.veredicto().pistas().asScala.toList
    val extra = List(
      new Metadato(Grupo, "Huella SHA-256", huella(archivo)),
      new Metadato(Grupo, "Extensión", revisarExtension(archivo.getName, resultado.formato())),
      new Metadato(Grupo, "Probabilidad de IA", probabilidadIA(pistas)))
    resultado.conDatosExtra(extra.asJava)

  /** SHA-256 leyendo el archivo por trozos de 64 KB, para no cargarlo entero en memoria. */
  private def huella(archivo: File): String =
    val sha = MessageDigest.getInstance("SHA-256")
    Using.resource(Files.newInputStream(archivo.toPath)) { entrada =>
      val trozo = new Array[Byte](64 * 1024)
      Iterator.continually(entrada.read(trozo))
        .takeWhile(_ != -1)
        .foreach(leidos => sha.update(trozo, 0, leidos))
    }
    HexFormat.of().formatHex(sha.digest())

  /** "foto.png" que por dentro es JPG -> avisa de que el archivo fue renombrado. */
  private def revisarExtension(nombre: String, formatoReal: String): String =
    val punto = nombre.lastIndexOf('.')
    val extension = if punto < 0 then None else Some(nombre.substring(punto + 1).toLowerCase)
    (extension, extension.flatMap(formatoEsperado.get)) match
      case (None, _)                                  => "El archivo no tiene extensión"
      case (Some(ext), None)                          => s"La extensión .$ext no es de un formato conocido"
      case (_, Some(_)) if formatoReal == "?"         => "No se pudo leer el contenido para compararlo"
      case (_, Some(esperado)) if esperado == formatoReal => "Coincide con el contenido"
      case (Some(ext), Some(_))                       => s"No coincide: dice .$ext pero el contenido es $formatoReal (¿archivo renombrado?)"

  /** Cada tipo de pista pesa distinto; se queda la más fuerte. */
  private def probabilidadIA(pistas: List[String]): String =
    val puntos = pistas.map {
      case p if p.contains("generada por IA")       => 100   // marca oficial IPTC: lo declara el propio generador
      case p if p.startsWith("Prompt")
             || p.startsWith("Flujo de trabajo")
             || p.startsWith("Metadatos de InvokeAI")
             || p.startsWith("Parámetros de generación") => 95    // el prompt guardado es casi una firma
      case p if p.contains("editada con IA")        => 80    // la imagen es real pero retocada con IA
      case p if p.startsWith("Generador de IA")     => 70    // el nombre de un programa se puede escribir a mano
      case _                                        => 50
    }
    puntos.maxOption match
      case Some(maximo) => s"$maximo %"
      case None         => "0 % (los metadatos no dicen nada; no prueba que sea real)"

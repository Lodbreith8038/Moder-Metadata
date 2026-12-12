package org.proyecto.persistencia;

import org.proyecto.analisis.Metadato;
import org.proyecto.analisis.ResultadoAnalisis;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;

/**
 * Guarda y consulta el historial de análisis en SQL Server (CRUD con JDBC).
 *
 * Cada archivo analizado es una fila de Historial y sus datos van a Metadatos.
 * Una copia modificada es otra fila con IdOrigen apuntando al original:
 * así quedan guardados los metadatos de antes y de después de la modificación.
 *
 * Todas las consultas usan PreparedStatement (los "?"), nunca texto pegado:
 * así un nombre de archivo raro no puede romper ni alterar la consulta (inyección SQL).
 */
public class HistorialDAO {

    /** Una fila del historial tal como se lista. */
    public record Registro(int id, String nombre, String rutaOriginal, String formato, String estrategia,
                           String motivo, String veredicto, LocalDateTime fecha, Integer idOrigen) {
    }

    private static final int BYTES_FIRMA = 16;

    // ------------------------------------------------------------------ Crear

    /**
     * Guarda un análisis y todos sus metadatos. Es "todo o nada": si falla un metadato,
     * no queda guardado el registro a medias (transacción).
     *
     * @param idOrigen null si es un archivo original; si es una copia modificada, el id del original
     * @return el IdHistorial asignado
     */
    public int guardar(ResultadoAnalisis r, String estrategia, String motivo, long latenciaMs, Integer idOrigen)
            throws SQLException {
        String sql = """
                INSERT INTO dbo.Historial (HashSHA256, NombreArchivo, RutaOriginal, TipoFormato, IdFormato,
                                           FirmaLeidaHex, TamanoBytes, VeredictoIA, Estrategia, Motivo, LatenciaMs, IdOrigen)
                VALUES (?, ?, ?, ?, (SELECT IdFormato FROM dbo.Formato WHERE Nombre = ?), ?, ?, ?, ?, ?, ?, ?)""";
        try (Connection con = ConexionSQL.conectar()) {
            con.setAutoCommit(false);
            try {
                int id;
                try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                    File archivo = r.archivo();
                    ps.setString(1, valorDe(r, "Huella SHA-256"));   // solo si la calculó la estrategia precisa
                    ps.setString(2, recortar(archivo.getName(), 255));
                    ps.setString(3, recortar(archivo.getAbsolutePath(), 1024));
                    ps.setString(4, recortar(r.formato(), 20));
                    ps.setString(5, r.formato());
                    ps.setString(6, firmaLeida(archivo));
                    ps.setLong(7, archivo.length());
                    ps.setString(8, recortar(veredicto(r), 400));
                    ps.setString(9, recortar(estrategia, 100));
                    ps.setString(10, recortar(motivo, 300));
                    ps.setLong(11, latenciaMs);
                    if (idOrigen == null) ps.setNull(12, Types.INTEGER); else ps.setInt(12, idOrigen);
                    ps.executeUpdate();
                    try (ResultSet claves = ps.getGeneratedKeys()) {
                        claves.next();
                        id = claves.getInt(1);
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO dbo.Metadatos (IdHistorial, Grupo, Clave, Valor) VALUES (?, ?, ?, ?)")) {
                    for (Metadato m : r.metadatos()) {
                        ps.setInt(1, id);
                        ps.setString(2, recortar(m.grupo(), 50));
                        ps.setString(3, recortar(m.clave(), 200));
                        ps.setString(4, recortar(m.valor(), 4000));
                        ps.addBatch();                              // se envían todos juntos: mucho más rápido
                    }
                    ps.executeBatch();
                }
                con.commit();
                return id;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    // ------------------------------------------------------------------ Leer

    /** Los últimos registros, del más nuevo al más antiguo. */
    public List<Registro> listar(int maximo) throws SQLException {
        String sql = """
                SELECT TOP (?) IdHistorial, NombreArchivo, RutaOriginal, TipoFormato, Estrategia,
                               Motivo, VeredictoIA, Fecha, IdOrigen
                FROM dbo.Historial ORDER BY IdHistorial DESC""";
        List<Registro> registros = new ArrayList<>();
        try (Connection con = ConexionSQL.conectar(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, maximo);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Timestamp fecha = rs.getTimestamp("Fecha");
                    int numeroOrigen = rs.getInt("IdOrigen");
                    Integer origen = rs.wasNull() ? null : numeroOrigen;   // wasNull se pregunta justo después de leerla
                    registros.add(new Registro(rs.getInt("IdHistorial"), rs.getString("NombreArchivo"),
                            rs.getString("RutaOriginal"), rs.getString("TipoFormato"), rs.getString("Estrategia"),
                            rs.getString("Motivo"), rs.getString("VeredictoIA"),
                            fecha == null ? null : fecha.toLocalDateTime(), origen));
                }
            }
        }
        return registros;
    }

    /** Los metadatos guardados de un registro (por ejemplo, el "antes" o el "después" de una modificación). */
    public List<Metadato> metadatosDe(int idHistorial) throws SQLException {
        List<Metadato> datos = new ArrayList<>();
        try (Connection con = ConexionSQL.conectar(); PreparedStatement ps = con.prepareStatement(
                "SELECT Grupo, Clave, Valor FROM dbo.Metadatos WHERE IdHistorial = ? ORDER BY IdMetadato")) {
            ps.setInt(1, idHistorial);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) datos.add(new Metadato(rs.getString(1), rs.getString(2), rs.getString(3)));
            }
        }
        return datos;
    }

    // ------------------------------------------------------------------ Actualizar

    /** Cambia la ruta guardada, por ejemplo si el archivo se movió de carpeta. */
    public boolean actualizarRuta(int idHistorial, String nuevaRuta) throws SQLException {
        try (Connection con = ConexionSQL.conectar(); PreparedStatement ps = con.prepareStatement(
                "UPDATE dbo.Historial SET RutaOriginal = ? WHERE IdHistorial = ?")) {
            ps.setString(1, recortar(nuevaRuta, 1024));
            ps.setInt(2, idHistorial);
            return ps.executeUpdate() == 1;
        }
    }

    // ------------------------------------------------------------------ Borrar

    /**
     * Borra un registro. Sus metadatos se borran solos (ON DELETE CASCADE).
     * Si tenía copias modificadas, esas copias se quedan, pero ya sin original.
     */
    public boolean borrar(int idHistorial) throws SQLException {
        try (Connection con = ConexionSQL.conectar()) {
            con.setAutoCommit(false);
            try (PreparedStatement soltarCopias = con.prepareStatement(
                         "UPDATE dbo.Historial SET IdOrigen = NULL WHERE IdOrigen = ?");
                 PreparedStatement borrar = con.prepareStatement(
                         "DELETE FROM dbo.Historial WHERE IdHistorial = ?")) {
                soltarCopias.setInt(1, idHistorial);
                soltarCopias.executeUpdate();
                borrar.setInt(1, idHistorial);
                boolean borrado = borrar.executeUpdate() == 1;
                con.commit();
                return borrado;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    // ------------------------------------------------------------------ ayudas

    /** Los primeros bytes del archivo en hexadecimal ("89 50 4E 47 ..."): la firma que se leyó de verdad. */
    private static String firmaLeida(File archivo) {
        try (InputStream in = new FileInputStream(archivo)) {
            return HexFormat.ofDelimiter(" ").withUpperCase().formatHex(in.readNBytes(BYTES_FIRMA));
        } catch (IOException e) {
            return null;
        }
    }

    private static String veredicto(ResultadoAnalisis r) {
        if (r.tieneError()) return "Error: " + r.error();
        if (!r.veredicto().hayEvidencia()) return "Sin evidencia de IA";
        return String.join("; ", r.veredicto().pistas());
    }

    private static String valorDe(ResultadoAnalisis r, String clave) {
        return r.metadatos().stream().filter(m -> m.clave().equals(clave)).map(Metadato::valor).findFirst().orElse(null);
    }

    /** Las columnas tienen un largo máximo: se recorta para que nunca falle por un texto muy largo. */
    private static String recortar(String texto, int maximo) {
        return texto == null || texto.length() <= maximo ? texto : texto.substring(0, maximo);
    }
}

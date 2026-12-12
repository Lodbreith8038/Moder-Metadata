package org.proyecto.persistencia;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Properties;

/**
 * Abre la conexión con SQL Server (MonsterASP o una instancia local).
 *
 * Los datos salen del archivo LOCAL .env (en la raíz del proyecto), que git ignora:
 *   DB_URL        -> dirección del servidor y nombre de la base
 *   DB_USUARIO    -> login (vacío = seguridad integrada de Windows, solo en local)
 *   DB_CONTRASENA -> contraseña
 * Así la contraseña nunca queda escrita en el código ni se sube al repositorio.
 * Para cambiar entre podman y MonsterASP solo se cambian esas líneas del .env.
 *
 * Quien use esta clase debe estar preparado para que falle (sin internet,
 * servidor caído...): el programa sigue funcionando y solo avisa.
 */
public final class ConexionSQL {

    // El formato CLAVE=valor del .env es el mismo que entiende java.util.Properties
    private static final Path RUTA_CONFIG = buscarHaciaArriba(Path.of(".env"));

    private ConexionSQL() {
    }

    /**
     * Busca la ruta en la carpeta actual y, si no está, en las de arriba que sigan siendo del proyecto
     * (las que tienen pom.xml). Así el .env se encuentra igual desde la raíz o desde un módulo. Lo usa: RUTA_CONFIG.
     */
    private static Path buscarHaciaArriba(Path ruta) {
        for (Path carpeta = Path.of("").toAbsolutePath(); carpeta != null; carpeta = carpeta.getParent()) {
            if (Files.exists(carpeta.resolve(ruta))) return carpeta.resolve(ruta);
            Path arriba = carpeta.getParent();
            if (arriba == null || !Files.exists(arriba.resolve("pom.xml"))) break;   // arriba ya no es del proyecto
        }
        return ruta;
    }

    /** Abre una conexión nueva. Hay que cerrarla con try-with-resources. */
    public static Connection conectar() throws SQLException {
        Properties p = leerConfiguracion();
        String url = p.getProperty("DB_URL", "").trim();
        String usuario = p.getProperty("DB_USUARIO", "").trim();
        String contrasena = p.getProperty("DB_CONTRASENA", "");

        if (url.isEmpty()) {
            throw new SQLException("Falta DB_URL en " + RUTA_CONFIG);
        }
        // Sin usuario: seguridad integrada (SQL Server local). Con usuario: login de SQL Server (MonsterASP).
        return usuario.isEmpty()
                ? DriverManager.getConnection(url)
                : DriverManager.getConnection(url, usuario, contrasena);
    }

    private static Properties leerConfiguracion() throws SQLException {
        if (!Files.isRegularFile(RUTA_CONFIG)) {
            throw new SQLException("No existe " + RUTA_CONFIG.toAbsolutePath()
                    + ". Copia .env.example a .env y complétalo.");
        }
        Properties p = new Properties();
        try (Reader lector = Files.newBufferedReader(RUTA_CONFIG, StandardCharsets.UTF_8)) {
            p.load(lector);
        } catch (IOException e) {
            throw new SQLException("No se pudo leer " + RUTA_CONFIG + ": " + e.getMessage(), e);
        }
        return p;
    }

    /** Prueba rápida: ejecutar este main para saber si la conexión funciona. */
    public static void main(String[] args) {
        try (Connection conexion = conectar()) {
            DatabaseMetaData info = conexion.getMetaData();
            System.out.println("Conectado a " + info.getDatabaseProductName() + " " + info.getDatabaseProductVersion());
            System.out.println("Base de datos: " + conexion.getCatalog());
            for (String tabla : new String[]{"Formato", "Historial", "Metadatos"}) {
                System.out.println("Tabla " + tabla + ": "
                        + (existeTabla(info, tabla) ? "existe" : "FALTA (ejecuta db/schema.sql)"));
            }
        } catch (SQLException e) {
            System.err.println("No se pudo conectar a SQL Server: " + e.getMessage());
        }
    }

    private static boolean existeTabla(DatabaseMetaData info, String nombre) throws SQLException {
        try (ResultSet rs = info.getTables(null, "dbo", nombre, new String[]{"TABLE"})) {
            return rs.next();
        }
    }
}

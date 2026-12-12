package org.proyecto.persistencia;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.proyecto.Archivos;
import org.proyecto.analisis.Metadato;
import org.proyecto.analisis.RegistroAnalizadores;
import org.proyecto.analisis.ResultadoAnalisis;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * CRUD contra la base real. Si no hay base (sin .env o el contenedor apagado),
 * estas pruebas se saltan en vez de fallar: el resto del proyecto no depende de ella.
 */
class HistorialDAOTest {

    private static boolean hayBase;
    private final HistorialDAO dao = new HistorialDAO();
    private final RegistroAnalizadores registro = new RegistroAnalizadores();

    @BeforeAll
    static void comprobarBase() {
        try (Connection c = ConexionSQL.conectar()) {
            hayBase = c.isValid(5);
        } catch (SQLException e) {
            hayBase = false;
        }
    }

    @Test
    void guardarListarActualizarYBorrar() throws SQLException {
        assumeTrue(hayBase, "No hay base de datos disponible");
        ResultadoAnalisis r = registro.analizar(Archivos.de("ia.png"));

        // Crear
        int id = dao.guardar(r, "precisa", "prueba automática", 12, null);
        try {
            // Leer
            assertTrue(dao.listar(20).stream().anyMatch(fila -> fila.id() == id && fila.nombre().equals("ia.png")));
            List<Metadato> guardados = dao.metadatosDe(id);
            assertEquals(r.metadatos().size(), guardados.size());
            assertTrue(guardados.contains(new Metadato("Archivo", "Formato detectado", "PNG")));

            // Actualizar
            assertTrue(dao.actualizarRuta(id, "/otra/carpeta/ia.png"));
            assertEquals("/otra/carpeta/ia.png",
                    dao.listar(20).stream().filter(f -> f.id() == id).findFirst().orElseThrow().rutaOriginal());
        } finally {
            // Borrar (sus metadatos se borran en cascada)
            assertTrue(dao.borrar(id));
        }
        assertTrue(dao.metadatosDe(id).isEmpty());
    }

    @Test
    void unaCopiaQuedaEnlazadaConSuOriginal() throws SQLException {
        assumeTrue(hayBase, "No hay base de datos disponible");
        int antes = dao.guardar(registro.analizar(Archivos.de("ia.jpg")), "precisa", "original", 5, null);
        int despues = dao.guardar(registro.analizar(Archivos.de("normal.jpg")), "precisa", "copia", 5, antes);
        try {
            HistorialDAO.Registro copia = dao.listar(20).stream().filter(f -> f.id() == despues).findFirst().orElseThrow();
            assertEquals(antes, copia.idOrigen());
        } finally {
            assertTrue(dao.borrar(antes));      // la copia queda, pero sin original
            assertNull(dao.listar(20).stream().filter(f -> f.id() == despues).findFirst().orElseThrow().idOrigen());
            assertTrue(dao.borrar(despues));
        }
    }
}

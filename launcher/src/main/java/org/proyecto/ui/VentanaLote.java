package org.proyecto.ui;

import org.proyecto.adaptacion.ConfiguracionAdaptativa;
import org.proyecto.adaptacion.MotorAdaptativo;
import org.proyecto.analisis.Metadato;
import org.proyecto.analisis.RegistroAnalizadores;
import org.proyecto.analisis.ResultadoAnalisis;
import org.proyecto.analisis.ResumenOrigen;
import org.proyecto.edicion.EditorMetadatos;
import org.proyecto.ia.VeredictoIA;
import org.proyecto.persistencia.HistorialDAO;

import javax.swing.*;
import javax.swing.border.Border;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Ventana principal: recibe una imagen o un lote (archivos o carpetas, con
 * botón o arrastrando), analiza cada uno en segundo plano y muestra:
 *   izquierda -> la lista del lote con una etiqueta "IA" / "Sin evidencia"
 *   derecha   -> una tabla: primero el resumen (¿hecho con IA?, creado con...) y después los metadatos
 */
public class VentanaLote extends JFrame {

    // Colores (los mismos tonos de la maqueta)
    static final Color FONDO = new Color(245, 247, 250);
    static final Color IA_FONDO = new Color(250, 238, 218), IA_TEXTO = new Color(133, 79, 11);
    static final Color NEUTRO_FONDO = new Color(236, 236, 232), NEUTRO_TEXTO = new Color(95, 94, 90);
    static final Color ERROR_FONDO = new Color(252, 235, 235), ERROR_TEXTO = new Color(163, 45, 45);

    private static final String TARJETA_VACIA = "vacia", TARJETA_LOTE = "lote";

    /** Lo que se guarda de cada archivo analizado, además del resultado. */
    private record Analizado(ResultadoAnalisis resultado, String estrategia, String motivo, Integer idBase) {
    }

    // Nombre para personas de cada estrategia (el id lo da la propia estrategia)
    private static final Map<String, String> NOMBRE_ESTRATEGIA = Map.of(
            "precisa", "Lectura precisa (Scala)",
            "rapida", "Lectura rápida (Java)",
            "segura", "Lectura segura (Java)");

    private final RegistroAnalizadores registro = new RegistroAnalizadores();   // solo si falla la configuración
    private final MotorAdaptativo<File, ResultadoAnalisis> motor;              // elige la estrategia de cada archivo
    private String errorConfiguracion;
    private final HistorialDAO historial = new HistorialDAO();
    private volatile String errorBase;            // null mientras la base funcione
    private final Set<String> yaAgregados = new HashSet<>();
    private final Map<ResultadoAnalisis, Analizado> detalles = new IdentityHashMap<>();
    private final Map<String, Integer> origenDeCopia = new ConcurrentHashMap<>();   // ruta de la copia -> id del original

    private final DefaultListModel<ResultadoAnalisis> modeloLista = new DefaultListModel<>();
    private final JList<ResultadoAnalisis> lista = new JList<>(modeloLista);

    private final DefaultTableModel modeloTabla = new DefaultTableModel(new Object[]{"Grupo", "Etiqueta", "Valor"}, 0) {
        @Override
        public boolean isCellEditable(int fila, int columna) {
            return false;   // aquí solo se mira; editar será en el panel de edición
        }
    };
    private final JTable tabla = new JTable(modeloTabla);
    private final TableRowSorter<DefaultTableModel> ordenador = new TableRowSorter<>(modeloTabla);
    private final JTextField buscador = new JTextField(18);

    private final JCheckBox verTecnicos = new JCheckBox("Ver datos técnicos");
    private List<Metadato> visibles = List.of();   // filas que muestra la tabla ahora mismo

    private static final String GRUPO_RESUMEN = "Resumen", GRUPO_ANALISIS = "Análisis";

    // Datos que no ayudan a saber de dónde viene el archivo: se ocultan salvo que se pidan.
    // Las fechas sueltas también: la fila "Fecha de creación" del resumen ya dice la que vale.
    private static final Set<String> DATOS_TECNICOS = Set.of(
            "Profundidad de bits", "Tipo de color", "Codificación", "Resolución", "Orientación",
            "Archivos internos", "Versión", "AppVersion", "Template", "TotalTime", "Characters",
            "Paragraphs", "language", "revision", "Manifiesto", "Huella SHA-256",
            "Fecha de creación", "Fecha de modificación");
    private final JLabel estado = new JLabel("Listo");
    private final CardLayout tarjetas = new CardLayout();
    private final JPanel centro = new JPanel(tarjetas);

    private int analizando = 0;   // cuántos lotes siguen en proceso

    public VentanaLote() {
        motor = crearMotor();
        setTitle("Moder-Metadata");
        setSize(1100, 680);
        setMinimumSize(new Dimension(760, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);

        JPanel raiz = new JPanel(new BorderLayout());
        raiz.setBackground(FONDO);
        setContentPane(raiz);

        raiz.add(crearBarraSuperior(), BorderLayout.NORTH);
        centro.add(crearZonaVacia(), TARJETA_VACIA);
        centro.add(crearVistaLote(), TARJETA_LOTE);
        raiz.add(centro, BorderLayout.CENTER);

        estado.setBorder(BorderFactory.createEmptyBorder(4, 10, 4, 10));
        raiz.add(estado, BorderLayout.SOUTH);

        // Se puede soltar archivos en cualquier parte de la ventana
        TransferHandler recibir = new RecibirArchivos();
        for (JComponent c : new JComponent[]{raiz, lista, tabla, centro}) c.setTransferHandler(recibir);
        if (errorConfiguracion != null) estado.setText("Sin sistema adaptativo: " + errorConfiguracion);
    }

    /** Lee config/adaptacion.json; si falta o está mal, la ventana sigue funcionando con el análisis simple. */
    private MotorAdaptativo<File, ResultadoAnalisis> crearMotor() {
        try {
            return new MotorAdaptativo<>(ConfiguracionAdaptativa.cargar(),
                    r -> r.tieneError() || r.valor().tieneError());   // qué cuenta como fallo para el Monitor
        } catch (IOException | RuntimeException e) {
            errorConfiguracion = e.getMessage();
            return null;
        }
    }

    // ------------------------------------------------------------------ construcción de la ventana

    private JComponent crearBarraSuperior() {
        JButton abrirArchivos = new JButton("Abrir archivos");
        JButton abrirCarpeta = new JButton("Abrir carpeta");
        JButton limpiar = new JButton("Limpiar lista");
        JButton quitarIA = new JButton("Quitar rastros de IA");

        abrirArchivos.addActionListener(e -> elegir(JFileChooser.FILES_ONLY));
        abrirCarpeta.addActionListener(e -> elegir(JFileChooser.DIRECTORIES_ONLY));
        limpiar.addActionListener(e -> limpiar());
        quitarIA.addActionListener(e -> quitarRastrosDeIA());

        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 8));
        barra.setBackground(Color.WHITE);
        barra.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(225, 225, 220)));
        barra.add(abrirArchivos);
        barra.add(abrirCarpeta);
        barra.add(limpiar);
        barra.add(quitarIA);
        barra.add(Box.createHorizontalStrut(16));
        barra.add(new JLabel("Buscar etiqueta:"));
        barra.add(buscador);
        barra.add(verTecnicos);
        verTecnicos.setOpaque(false);
        verTecnicos.addActionListener(e -> mostrar(lista.getSelectedValue()));

        buscador.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { filtrar(); }
            public void removeUpdate(DocumentEvent e) { filtrar(); }
            public void changedUpdate(DocumentEvent e) { filtrar(); }
        });
        return barra;
    }

    /** Lo que se ve antes de cargar nada: la zona de arrastre del diseño original. */
    private JComponent crearZonaVacia() {
        JPanel zona = new JPanel(new BorderLayout());
        zona.setBackground(Color.WHITE);
        zona.setBorder(BorderFactory.createDashedBorder(new Color(200, 70, 60), 2f, 8f, 6f, true));

        JLabel mensaje = new JLabel("<html><center>Arrastra aquí tus imágenes o carpetas<br>"
                + "<font size='-1' color='#777777'>Imágenes PNG y JPG, PDF, Word, Excel y PowerPoint · se analiza todo el lote</font></center></html>",
                SwingConstants.CENTER);
        mensaje.setFont(mensaje.getFont().deriveFont(Font.BOLD, 20f));
        zona.add(mensaje, BorderLayout.CENTER);

        JButton boton = new JButton("Seleccionar archivos");
        boton.addActionListener(e -> elegir(JFileChooser.FILES_ONLY));
        JPanel pie = new JPanel();
        pie.setOpaque(false);
        pie.setBorder(BorderFactory.createEmptyBorder(0, 10, 30, 10));
        pie.add(boton);
        zona.add(pie, BorderLayout.SOUTH);

        JPanel margen = new JPanel(new BorderLayout());
        margen.setBackground(FONDO);
        margen.setBorder(BorderFactory.createEmptyBorder(40, 70, 40, 70));
        margen.add(zona);
        margen.setTransferHandler(new RecibirArchivos());
        zona.setTransferHandler(new RecibirArchivos());
        return margen;
    }

    private JComponent crearVistaLote() {
        // Izquierda: lista del lote
        lista.setCellRenderer(new FilaLote());
        lista.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        lista.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) mostrar(lista.getSelectedValue());
        });
        JScrollPane izquierda = new JScrollPane(lista);
        izquierda.setMinimumSize(new Dimension(220, 100));

        // Derecha: la tabla (primero el resumen, después los metadatos)

        tabla.setRowSorter(ordenador);
        tabla.setRowHeight(24);
        tabla.setAutoResizeMode(JTable.AUTO_RESIZE_LAST_COLUMN);
        tabla.getColumnModel().getColumn(0).setMinWidth(90);
        tabla.getColumnModel().getColumn(0).setMaxWidth(140);
        tabla.getColumnModel().getColumn(1).setMinWidth(170);
        tabla.getColumnModel().getColumn(1).setMaxWidth(320);
        tabla.getColumnModel().getColumn(2).setPreferredWidth(600);
        tabla.setToolTipText("Doble clic en una fila para ver el valor completo");
        tabla.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && tabla.getSelectedRow() >= 0) verValorCompleto();
            }
        });

        JPanel derecha = new JPanel(new BorderLayout());
        derecha.add(new JScrollPane(tabla), BorderLayout.CENTER);

        JSplitPane division = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, izquierda, derecha);
        division.setDividerLocation(280);
        division.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));
        division.setBackground(FONDO);
        return division;
    }

    // ------------------------------------------------------------------ cargar y analizar

    private void elegir(int modo) {
        JFileChooser selector = new JFileChooser();
        selector.setFileSelectionMode(modo);
        selector.setMultiSelectionEnabled(true);
        if (selector.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            agregar(List.of(selector.getSelectedFiles()));
        }
    }

    /** Recibe archivos y/o carpetas y los analiza sin congelar la ventana. */
    void agregar(List<File> entradas) {
        List<File> archivos = new ArrayList<>();
        for (File f : expandir(entradas)) {
            if (yaAgregados.add(f.getAbsolutePath())) archivos.add(f);
        }
        if (archivos.isEmpty()) {
            estado.setText("No hay archivos nuevos para analizar");
            return;
        }
        tarjetas.show(centro, TARJETA_LOTE);
        analizando++;

        // SwingWorker: analiza en otro hilo y va pasando los resultados a la ventana
        new SwingWorker<Void, Analizado>() {
            private int hechos = 0;

            @Override
            protected Void doInBackground() {
                for (File f : archivos) publish(analizarYGuardar(f));
                return null;
            }

            @Override
            protected void process(List<Analizado> nuevos) {
                for (Analizado a : nuevos) {
                    detalles.put(a.resultado(), a);
                    modeloLista.addElement(a.resultado());
                }
                hechos += nuevos.size();
                if (lista.getSelectedIndex() < 0) lista.setSelectedIndex(0);
                estado.setText("Analizando " + hechos + " de " + archivos.size() + "…");
            }

            @Override
            protected void done() {
                analizando--;
                if (analizando == 0) mostrarResumen();
            }
        }.execute();
    }

    /**
     * Se ejecuta en el hilo de fondo: el motor elige la estrategia, analiza el archivo
     * y el resultado se guarda en la base (si hay base).
     */
    private Analizado analizarYGuardar(File f) {
        ResultadoAnalisis r;
        String estrategia, motivo;
        long ms;
        if (motor != null) {
            MotorAdaptativo.Paso<ResultadoAnalisis> paso = motor.procesar(f);
            estrategia = paso.resultado().estrategia();
            motivo = paso.motivo();
            ms = paso.resultado().duracionMs();
            r = paso.resultado().valor() != null ? paso.resultado().valor()
                    // la estrategia falló antes de analizar (por ejemplo, archivo vacío)
                    : new ResultadoAnalisis(f, "?", List.of(), VeredictoIA.sinEvidencia(), paso.resultado().error());
        } else {
            long inicio = System.nanoTime();
            r = registro.analizar(f);
            estrategia = "simple";
            motivo = "Sin sistema adaptativo: " + errorConfiguracion;
            ms = (System.nanoTime() - inicio) / 1_000_000;
        }

        Integer id = null;
        if (errorBase == null) {
            try {
                id = historial.guardar(r, estrategia, motivo, ms, origenDeCopia.get(f.getAbsolutePath()));
            } catch (SQLException e) {
                errorBase = e.getMessage();           // se avisa una vez y se sigue sin base
            }
        }
        return new Analizado(r, estrategia, motivo, id);
    }

    /** Las carpetas se recorren por dentro (con subcarpetas) y se quedan solo los archivos. */
    private static List<File> expandir(List<File> entradas) {
        List<File> archivos = new ArrayList<>();
        for (File f : entradas) {
            if (f.isFile()) {
                archivos.add(f);
            } else if (f.isDirectory()) {
                try (Stream<Path> rutas = Files.walk(f.toPath())) {
                    rutas.filter(Files::isRegularFile).sorted().forEach(p -> archivos.add(p.toFile()));
                } catch (IOException | UncheckedIOException e) {
                    // carpeta sin permisos: seguimos con lo demás
                }
            }
        }
        return archivos;
    }

    private void limpiar() {
        modeloLista.clear();
        yaAgregados.clear();
        detalles.clear();
        if (motor != null) motor.reiniciar();       // el Monitor empieza a medir de cero
        modeloTabla.setRowCount(0);
        tarjetas.show(centro, TARJETA_VACIA);
        estado.setText("Listo");
    }

    private void mostrarResumen() {
        int ia = 0, errores = 0;
        for (int i = 0; i < modeloLista.size(); i++) {
            ResultadoAnalisis r = modeloLista.get(i);
            if (r.tieneError()) errores++;
            else if (r.veredicto().hayEvidencia()) ia++;
        }
        estado.setText(modeloLista.size() + " archivos · " + ia + " con evidencia de IA · "
                + errores + " no se pudieron leer · "
                + (errorBase == null ? "historial guardado en la base" : "sin base de datos (" + errorBase + ")"));
    }

    // ------------------------------------------------------------------ quitar rastros de IA

    /** Crea una copia sin rastros de IA del archivo seleccionado y la analiza como uno más. */
    private void quitarRastrosDeIA() {
        ResultadoAnalisis r = lista.getSelectedValue();
        if (r == null) {
            JOptionPane.showMessageDialog(this, "Primero selecciona un archivo de la lista.");
            return;
        }
        estado.setText("Creando copia sin rastros de IA de " + r.archivo().getName() + "…");
        new SwingWorker<File, Void>() {
            @Override
            protected File doInBackground() throws IOException {
                return EditorMetadatos.quitarRastrosDeIA(r);
            }

            @Override
            protected void done() {
                try {
                    File copia = get();
                    Analizado original = detalles.get(r);
                    if (original != null && original.idBase() != null) {
                        origenDeCopia.put(copia.getAbsolutePath(), original.idBase());   // enlaza el "después" con el "antes"
                    }
                    agregar(List.of(copia));
                    JOptionPane.showMessageDialog(VentanaLote.this, "Se creó la copia " + copia.getName()
                            + "\nen la misma carpeta. El original no se ha tocado.");
                } catch (ExecutionException e) {
                    estado.setText("No se creó la copia");
                    JOptionPane.showMessageDialog(VentanaLote.this, e.getCause().getMessage(),
                            "Quitar rastros de IA", JOptionPane.WARNING_MESSAGE);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }
        }.execute();
    }

    // ------------------------------------------------------------------ mostrar un resultado

    private void mostrar(ResultadoAnalisis r) {
        modeloTabla.setRowCount(0);
        visibles = List.of();
        if (r == null) return;

        // Primero las filas de resumen (¿IA?, creado con...), después los metadatos leídos
        List<Metadato> filas = new ArrayList<>(filasDeResumen(r));
        r.metadatos().stream()
                .filter(m -> verTecnicos.isSelected() || !DATOS_TECNICOS.contains(m.clave()))   // bits, color...: solo si se piden
                .forEach(filas::add);
        Analizado a = detalles.get(r);
        if (a != null) {
            filas.add(new Metadato(GRUPO_ANALISIS, "Método usado", NOMBRE_ESTRATEGIA.getOrDefault(a.estrategia(), a.estrategia())));
            filas.add(new Metadato(GRUPO_ANALISIS, "Por qué ese método", a.motivo()));
        }

        visibles = filas;
        for (Metadato m : visibles) {
            modeloTabla.addRow(new Object[]{m.grupo(), m.clave(), resumir(m.valor())});
        }
    }

    /** Las primeras filas de la tabla: lo que la persona quiere saber de un vistazo. */
    private static List<Metadato> filasDeResumen(ResultadoAnalisis r) {
        if (r.tieneError()) {
            return List.of(new Metadato(GRUPO_RESUMEN, "¿Hecho con IA?", "No se pudo leer el archivo: " + r.error()));
        }
        ResumenOrigen origen = ResumenOrigen.de(r.metadatos());
        return List.of(
                new Metadato(GRUPO_RESUMEN, "¿Hecho con IA?", r.veredicto().hayEvidencia() ? "Sí" : "No"),
                new Metadato(GRUPO_RESUMEN, "Creado con", origen.creadoCon()),
                new Metadato(GRUPO_RESUMEN, "Fecha de creación", origen.fechaCreacion()),
                new Metadato(GRUPO_RESUMEN, "¿Modificado?", origen.modificado() ? "Sí, con " + origen.modificadoCon() : "No"));
    }

    /** En la tabla mostramos una línea; el valor completo se ve con doble clic. */
    private static String resumir(String valor) {
        if (valor == null) return "";
        String una = valor.replace('\n', ' ').replace('\r', ' ');
        return una.length() > 300 ? una.substring(0, 300) + " …" : una;
    }

    private void verValorCompleto() {
        ResultadoAnalisis r = lista.getSelectedValue();
        int fila = tabla.convertRowIndexToModel(tabla.getSelectedRow());
        if (r == null || fila >= visibles.size()) return;
        Metadato m = visibles.get(fila);   // la tabla muestra "visibles", no todos los metadatos

        JTextArea area = new JTextArea(m.valor(), 18, 60);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setCaretPosition(0);
        JOptionPane.showMessageDialog(this, new JScrollPane(area),
                m.grupo() + " / " + m.clave(), JOptionPane.PLAIN_MESSAGE);
    }

    private void filtrar() {
        String texto = buscador.getText().trim();
        ordenador.setRowFilter(texto.isEmpty() ? null
                : RowFilter.regexFilter("(?i)" + Pattern.quote(texto), 0, 1, 2));
    }

    private static String escapar(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    // ------------------------------------------------------------------ piezas pequeñas

    /** Cómo se dibuja cada archivo en la lista: nombre + etiqueta de color. */
    private static class FilaLote extends JPanel implements ListCellRenderer<ResultadoAnalisis> {
        private final JLabel nombre = new JLabel();
        private final JLabel etiqueta = new JLabel();
        private final Border borde = BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(235, 235, 230)),
                BorderFactory.createEmptyBorder(6, 8, 6, 8));

        FilaLote() {
            super(new BorderLayout(8, 0));
            etiqueta.setOpaque(true);
            etiqueta.setFont(etiqueta.getFont().deriveFont(11f));
            etiqueta.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
            add(nombre, BorderLayout.CENTER);
            add(etiqueta, BorderLayout.EAST);
            setBorder(borde);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends ResultadoAnalisis> l, ResultadoAnalisis r,
                                                      int indice, boolean seleccionado, boolean foco) {
            nombre.setText(r.archivo().getName());
            nombre.setToolTipText(r.archivo().getAbsolutePath());
            if (r.tieneError()) {
                colorear(etiqueta, r.formato().equals("Desconocido") ? "No soportado" : "Error", ERROR_FONDO, ERROR_TEXTO);
            } else if (r.veredicto().hayEvidencia()) {
                colorear(etiqueta, "IA", IA_FONDO, IA_TEXTO);
            } else {
                colorear(etiqueta, "Sin evidencia", NEUTRO_FONDO, NEUTRO_TEXTO);
            }
            setBackground(seleccionado ? l.getSelectionBackground() : Color.WHITE);
            nombre.setForeground(seleccionado ? l.getSelectionForeground() : Color.DARK_GRAY);
            return this;
        }

        private static void colorear(JLabel l, String texto, Color fondo, Color letra) {
            l.setText(texto);
            l.setBackground(fondo);
            l.setForeground(letra);
        }
    }

    /** Acepta archivos y carpetas arrastrados desde el explorador. */
    private class RecibirArchivos extends TransferHandler {
        @Override
        public boolean canImport(TransferSupport soporte) {
            return soporte.isDataFlavorSupported(DataFlavor.javaFileListFlavor);
        }

        @Override
        @SuppressWarnings("unchecked")
        public boolean importData(TransferSupport soporte) {
            if (!canImport(soporte)) return false;
            try {
                agregar((List<File>) soporte.getTransferable().getTransferData(DataFlavor.javaFileListFlavor));
                return true;
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(VentanaLote.this, "No se pudieron recibir los archivos: " + ex.getMessage());
                return false;
            }
        }
    }
}

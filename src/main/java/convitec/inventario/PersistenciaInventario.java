package convitec.inventario;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Archivos locales de una sede:
 * <ul>
 *   <li>{@code productos.json}: catálogo global.</li>
 *   <li>{@code inventario.json}: existencias por sede y reservas locales en un solo
 *       archivo, para que confirmar una reserva (que toca ambas) sea una escritura atómica.</li>
 * </ul>
 * Cada escritura va a un archivo temporal que luego reemplaza al original, así un
 * cierre inesperado nunca deja un archivo a medio escribir.
 */
final class PersistenciaInventario {

    record FilaExistencia(String codigo, String sede, int cantidad) {
    }

    record FilaReserva(String pedido, String codigo, int cantidad) {
    }

    record Estado(FilaExistencia[] existencias, FilaReserva[] reservas) {
    }

    private static final String EXISTENCIA = "existencia";
    private static final String RESERVA = "reserva";

    private final Path productos;
    private final Path inventario;

    PersistenciaInventario(Path carpeta) throws IOException {
        Files.createDirectories(carpeta);
        productos = carpeta.resolve("productos.json");
        inventario = carpeta.resolve("inventario.json");
    }

    Producto[] cargarProductos() throws IOException {
        return Files.exists(productos) ? leerProductos(productos) : new Producto[0];
    }

    static Producto[] leerProductos(Path archivo) throws IOException {
        Json.Objeto[] objetos = leer(archivo);
        Producto[] resultado = new Producto[objetos.length];
        for (int i = 0; i < objetos.length; i++) {
            Json.Objeto objeto = objetos[i];
            try {
                resultado[i] = new Producto(objeto.texto("codigo"), objeto.texto("nombre"),
                        objeto.texto("descripcion"), objeto.texto("categoria"), objeto.entero("precio"));
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException(archivo.getFileName() + ", producto " + (i + 1)
                        + ": " + error.getMessage(), error);
            }
        }
        return resultado;
    }

    void guardarProductos(Producto[] lista) throws IOException {
        Json.Escritor escritor = new Json.Escritor();
        for (Producto producto : lista) {
            escritor.objeto()
                    .campo("codigo", producto.codigo())
                    .campo("nombre", producto.nombre())
                    .campo("descripcion", producto.descripcion())
                    .campo("categoria", producto.categoria())
                    .campo("precio", producto.precio());
        }
        escribirAtomico(productos, escritor.terminar());
    }

    Estado cargarEstado() throws IOException {
        if (!Files.exists(inventario)) {
            return new Estado(new FilaExistencia[0], new FilaReserva[0]);
        }
        Json.Objeto[] objetos = leer(inventario);
        FilaExistencia[] existencias = new FilaExistencia[objetos.length];
        FilaReserva[] reservas = new FilaReserva[objetos.length];
        int cantidadExistencias = 0;
        int cantidadReservas = 0;
        for (int i = 0; i < objetos.length; i++) {
            Json.Objeto objeto = objetos[i];
            try {
                String tipo = objeto.texto("tipo");
                if (EXISTENCIA.equals(tipo)) {
                    existencias[cantidadExistencias++] = new FilaExistencia(objeto.texto("codigo"),
                            objeto.texto("sede"), objeto.enteroInt("cantidad"));
                } else if (RESERVA.equals(tipo)) {
                    reservas[cantidadReservas++] = new FilaReserva(objeto.texto("pedido"),
                            objeto.texto("codigo"), objeto.enteroInt("cantidad"));
                } else {
                    throw new IllegalArgumentException("Tipo desconocido: " + tipo);
                }
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("inventario.json, registro " + (i + 1)
                        + ": " + error.getMessage(), error);
            }
        }
        return new Estado(java.util.Arrays.copyOf(existencias, cantidadExistencias),
                java.util.Arrays.copyOf(reservas, cantidadReservas));
    }

    void guardarEstado(FilaExistencia[] existencias, FilaReserva[] reservas) throws IOException {
        Json.Escritor escritor = new Json.Escritor();
        for (FilaExistencia fila : existencias) {
            escritor.objeto().campo("tipo", EXISTENCIA).campo("codigo", fila.codigo())
                    .campo("sede", fila.sede()).campo("cantidad", fila.cantidad());
        }
        for (FilaReserva fila : reservas) {
            escritor.objeto().campo("tipo", RESERVA).campo("pedido", fila.pedido())
                    .campo("codigo", fila.codigo()).campo("cantidad", fila.cantidad());
        }
        escribirAtomico(inventario, escritor.terminar());
    }

    private static Json.Objeto[] leer(Path archivo) throws IOException {
        try {
            return Json.leerArreglo(Files.readString(archivo, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException(archivo.getFileName() + ": " + error.getMessage(), error);
        }
    }

    private static void escribirAtomico(Path destino, String contenido) throws IOException {
        Path temporal = destino.resolveSibling(destino.getFileName() + ".tmp");
        Files.writeString(temporal, contenido, StandardCharsets.UTF_8);
        try {
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException error) {
            Files.move(temporal, destino, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

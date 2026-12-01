package convitec.pedidos;

import convitec.inventario.Json;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;

/**
 * Archivo {@code pedidos.json} de una sede: un registro por pedido y uno por línea, con el mismo
 * formato de objetos planos que usa el inventario ({@link Json}). Las líneas van después de su pedido.
 *
 * <pre>
 * {"tipo": "pedido", "id": "SJO-000001", "fecha": "2026-12-01T10:15:00", "sede": "SJO",
 *  "destino": "Cartago", "estado": "PENDIENTE", "motivo": "", "confirmado": 1,
 *  "fechaEntrega": "", "minutos": -1}
 * {"tipo": "linea", "pedido": "SJO-000001", "codigo": "BEB-001", "nombre": "Agua Cristal 600 ml",
 *  "cantidad": 3, "precio": 700, "sede": "ALA"}
 * </pre>
 *
 * Cada escritura va a un archivo temporal que luego reemplaza al original, así un cierre inesperado
 * nunca deja el archivo a medio escribir.
 */
final class PersistenciaPedidos {

    private static final String PEDIDO = "pedido";
    private static final String LINEA = "linea";

    private final Path archivo;

    PersistenciaPedidos(Path carpeta) throws IOException {
        Files.createDirectories(carpeta);
        archivo = carpeta.resolve("pedidos.json");
    }

    /**
     * Lee los pedidos guardados en el orden del archivo.
     *
     * @throws IllegalArgumentException si el archivo está mal formado o es inconsistente
     */
    Pedido[] cargar() throws IOException {
        if (!Files.exists(archivo)) {
            return new Pedido[0];
        }
        Json.Objeto[] objetos;
        try {
            objetos = Json.leerArreglo(Files.readString(archivo, StandardCharsets.UTF_8));
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("pedidos.json: " + error.getMessage(), error);
        }
        Pedido[] pedidos = new Pedido[objetos.length];
        int cantidad = 0;
        int i = 0;
        while (i < objetos.length) {
            Json.Objeto cabecera = objetos[i];
            try {
                if (!PEDIDO.equals(cabecera.texto("tipo"))) {
                    throw new IllegalArgumentException("se esperaba un pedido antes de sus líneas");
                }
                String id = cabecera.texto("id");
                int inicio = ++i;
                while (i < objetos.length && LINEA.equals(objetos[i].texto("tipo"))) {
                    if (!id.equals(objetos[i].texto("pedido"))) {
                        throw new IllegalArgumentException("la línea " + (i + 1) + " no pertenece al pedido " + id);
                    }
                    i++;
                }
                LineaPedido[] lineas = new LineaPedido[i - inicio];
                for (int j = 0; j < lineas.length; j++) {
                    Json.Objeto linea = objetos[inicio + j];
                    lineas[j] = new LineaPedido(linea.texto("codigo"), linea.texto("nombre"),
                            linea.enteroInt("cantidad"), linea.entero("precio"), linea.texto("sede"));
                }
                String fechaEntrega = cabecera.texto("fechaEntrega");
                pedidos[cantidad++] = new Pedido(id, fecha(cabecera.texto("fecha")), cabecera.texto("sede"),
                        cabecera.texto("destino"), lineas, estado(cabecera.texto("estado")),
                        cabecera.texto("motivo"), cabecera.entero("confirmado") == 1,
                        fechaEntrega.isEmpty() ? null : fecha(fechaEntrega), cabecera.entero("minutos"));
            } catch (IllegalArgumentException error) {
                throw new IllegalArgumentException("pedidos.json, registro " + Math.min(i + 1, objetos.length)
                        + ": " + error.getMessage(), error);
            }
        }
        Pedido[] resultado = new Pedido[cantidad];
        System.arraycopy(pedidos, 0, resultado, 0, cantidad);
        return resultado;
    }

    void guardar(Pedido[] pedidos) throws IOException {
        Json.Escritor escritor = new Json.Escritor();
        for (Pedido pedido : pedidos) {
            escritor.objeto()
                    .campo("tipo", PEDIDO)
                    .campo("id", pedido.id())
                    .campo("fecha", pedido.fecha().toString())
                    .campo("sede", pedido.sedeRegistro())
                    .campo("destino", pedido.destino())
                    .campo("estado", pedido.estado().name())
                    .campo("motivo", pedido.motivo())
                    .campo("confirmado", pedido.confirmado() ? 1 : 0)
                    .campo("fechaEntrega", pedido.fechaEntrega() == null ? "" : pedido.fechaEntrega().toString())
                    .campo("minutos", pedido.minutosTraslado());
            for (LineaPedido linea : pedido.lineas()) {
                escritor.objeto()
                        .campo("tipo", LINEA)
                        .campo("pedido", pedido.id())
                        .campo("codigo", linea.codigo())
                        .campo("nombre", linea.nombre())
                        .campo("cantidad", linea.cantidad())
                        .campo("precio", linea.precioUnitario())
                        .campo("sede", linea.sedeProveedora());
            }
        }
        escribirAtomico(escritor.terminar());
    }

    private static LocalDateTime fecha(String texto) {
        try {
            return LocalDateTime.parse(texto);
        } catch (DateTimeParseException error) {
            throw new IllegalArgumentException("fecha inválida: " + texto, error);
        }
    }

    private static EstadoPedido estado(String texto) {
        for (EstadoPedido estado : EstadoPedido.values()) {
            if (estado.name().equals(texto)) {
                return estado;
            }
        }
        throw new IllegalArgumentException("estado desconocido: " + texto);
    }

    private void escribirAtomico(String contenido) throws IOException {
        Path temporal = archivo.resolveSibling(archivo.getFileName() + ".tmp");
        Files.writeString(temporal, contenido, StandardCharsets.UTF_8);
        try {
            Files.move(temporal, archivo, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException error) {
            Files.move(temporal, archivo, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}

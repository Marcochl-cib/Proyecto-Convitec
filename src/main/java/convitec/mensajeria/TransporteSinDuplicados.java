package convitec.mensajeria;

import convitec.inventario.ArbolAVL;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Decorator de {@link Transporte}: descarta los mensajes cuyo id ya se procesó. Los ids se guardan
 * en un archivo local (uno por línea) y se recuperan al reiniciar, así un duplicado tardío no
 * vuelve a ejecutar, por ejemplo, un RESERVAR de un pedido que ya se confirmó.
 *
 * <p>El id se anota después de procesar el mensaje: si la sede se cae a la mitad, el mensaje se
 * reintenta (las operaciones del inventario son idempotentes) en lugar de perderse.
 */
public final class TransporteSinDuplicados implements Transporte {

    private static final Logger LOG = Logger.getLogger(TransporteSinDuplicados.class.getName());

    private final Transporte delegado;
    private final Path archivo;
    private final ArbolAVL<Boolean> procesados = new ArbolAVL<>();

    public TransporteSinDuplicados(Transporte delegado, Path archivo) throws IOException {
        this.delegado = delegado;
        this.archivo = archivo;
        cargar();
    }

    private void cargar() throws IOException {
        Path carpeta = archivo.toAbsolutePath().getParent();
        if (carpeta != null) {
            Files.createDirectories(carpeta);
        }
        if (!Files.exists(archivo)) {
            return;
        }
        for (String linea : Files.readAllLines(archivo, StandardCharsets.UTF_8)) {
            String id = linea.strip();
            if (!id.isEmpty() && !procesados.contiene(id)) {
                procesados.insertar(id, Boolean.TRUE);
            }
        }
    }

    @Override
    public void iniciar(String sedeLocal, ReceptorMensajes receptor) throws IOException {
        delegado.iniciar(sedeLocal, mensaje -> {
            if (yaProcesado(mensaje.id())) {
                return;
            }
            receptor.recibir(mensaje);
            marcar(mensaje.id());
        });
    }

    private synchronized boolean yaProcesado(String id) {
        return procesados.contiene(id);
    }

    private synchronized void marcar(String id) {
        if (procesados.contiene(id)) {
            return;
        }
        procesados.insertar(id, Boolean.TRUE);
        try {
            Files.writeString(archivo, id + System.lineSeparator(), StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException e) {
            LOG.log(Level.WARNING, "No se pudo guardar el id de mensaje procesado " + id, e);
        }
    }

    @Override
    public void enviar(String sedeDestino, Mensaje mensaje) throws IOException {
        delegado.enviar(sedeDestino, mensaje);
    }

    @Override
    public void difundir(Mensaje mensaje) throws IOException {
        delegado.difundir(mensaje);
    }

    @Override
    public void cerrar() {
        delegado.cerrar();
    }
}

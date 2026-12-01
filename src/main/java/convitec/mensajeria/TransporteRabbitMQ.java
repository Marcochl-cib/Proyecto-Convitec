package convitec.mensajeria;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.DeliverCallback;
import com.rabbitmq.client.MessageProperties;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Transporte con RabbitMQ. Cada sede tiene una cola durable {@code convitec.sede.<SEDE>} enlazada a:
 * <ul>
 *   <li>el exchange directo {@code convitec.sedes} con la clave igual al código de la sede (mensajes
 *       dirigidos: reservar, responder, confirmar, liberar);</li>
 *   <li>el exchange fanout {@code convitec.sync} (mensajes difundidos: sincronización).</li>
 * </ul>
 * Los mensajes son persistentes y se confirman (ack) solo después de procesarlos, así una sede que se
 * cae no pierde lo que le llegó. Un mensaje ilegible se descarta para no bloquear la cola.
 */
public final class TransporteRabbitMQ implements Transporte {

    private static final Logger LOG = Logger.getLogger(TransporteRabbitMQ.class.getName());

    static final String EXCHANGE_SEDES = "convitec.sedes";
    static final String EXCHANGE_SYNC = "convitec.sync";
    static final String PREFIJO_COLA = "convitec.sede.";

    private final String host;
    private final int puerto;
    private final String usuario;
    private final String clave;

    private Connection conexion;
    private Channel canalPublicar;
    private Channel canalConsumir;

    public TransporteRabbitMQ(String host, int puerto, String usuario, String clave) {
        this.host = host;
        this.puerto = puerto;
        this.usuario = usuario;
        this.clave = clave;
    }

    @Override
    public synchronized void iniciar(String sedeLocal, ReceptorMensajes receptor) throws IOException {
        ConnectionFactory fabrica = new ConnectionFactory();
        fabrica.setHost(host);
        fabrica.setPort(puerto);
        fabrica.setUsername(usuario);
        fabrica.setPassword(clave);
        fabrica.setConnectionTimeout(5000);
        fabrica.setAutomaticRecoveryEnabled(true);
        fabrica.setNetworkRecoveryInterval(3000);
        try {
            conexion = fabrica.newConnection("convitec-" + sedeLocal);
        } catch (TimeoutException e) {
            throw new IOException("No se pudo conectar a RabbitMQ en " + host + ":" + puerto, e);
        }
        canalPublicar = conexion.createChannel();
        canalConsumir = conexion.createChannel();

        canalConsumir.exchangeDeclare(EXCHANGE_SEDES, "direct", true);
        canalConsumir.exchangeDeclare(EXCHANGE_SYNC, "fanout", true);
        String cola = PREFIJO_COLA + sedeLocal;
        canalConsumir.queueDeclare(cola, true, false, false, null);
        canalConsumir.queueBind(cola, EXCHANGE_SEDES, sedeLocal);
        canalConsumir.queueBind(cola, EXCHANGE_SYNC, "");
        canalConsumir.basicQos(1);

        DeliverCallback alRecibir = (etiqueta, entrega) -> {
            long marca = entrega.getEnvelope().getDeliveryTag();
            try {
                String texto = new String(entrega.getBody(), StandardCharsets.UTF_8);
                receptor.recibir(CodecMensaje.decodificar(texto));
                canalConsumir.basicAck(marca, false);
            } catch (RuntimeException e) {
                LOG.log(Level.WARNING, "Mensaje descartado: " + e.getMessage(), e);
                canalConsumir.basicNack(marca, false, false);
            }
        };
        canalConsumir.basicConsume(cola, false, alRecibir, etiqueta -> { });
    }

    @Override
    public void enviar(String sedeDestino, Mensaje mensaje) throws IOException {
        publicar(EXCHANGE_SEDES, sedeDestino, mensaje);
    }

    @Override
    public void difundir(Mensaje mensaje) throws IOException {
        publicar(EXCHANGE_SYNC, "", mensaje);
    }

    private void publicar(String exchange, String clave, Mensaje mensaje) throws IOException {
        byte[] cuerpo = CodecMensaje.codificar(mensaje).getBytes(StandardCharsets.UTF_8);
        Channel canal = canalPublicar;
        if (canal == null) {
            throw new IOException("El transporte no está iniciado");
        }
        synchronized (canal) { // un Channel no admite publicar desde varios hilos a la vez
            canal.basicPublish(exchange, clave, MessageProperties.PERSISTENT_TEXT_PLAIN, cuerpo);
        }
    }

    @Override
    public synchronized void cerrar() {
        try {
            if (conexion != null && conexion.isOpen()) {
                conexion.close();
            }
        } catch (IOException e) {
            LOG.log(Level.FINE, "Error al cerrar la conexión con RabbitMQ", e);
        } finally {
            conexion = null;
            canalPublicar = null;
            canalConsumir = null;
        }
    }
}

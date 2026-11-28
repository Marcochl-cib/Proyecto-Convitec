package convitec.mensajeria;

import convitec.inventario.ArbolAVL;
import convitec.inventario.Inventario;
import convitec.inventario.Producto;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Mensajería de una sede: mantiene sincronizado el inventario global y permite reservar,
 * confirmar y liberar unidades en otras sedes. Cada sede solo modifica su propio inventario:
 * las demás se lo piden por mensaje y ella decide (RNF 14).
 *
 * <p>Uso (persona 3, pedidos): {@link #reservarEn}, {@link #confirmarEn} y {@link #liberarEn}
 * funcionan igual con la sede local o una remota.
 */
public final class ServicioMensajeria {

    private static final Logger LOG = Logger.getLogger(ServicioMensajeria.class.getName());

    /** Una reserva remota a la espera de respuesta. */
    private static final class Espera {
        final CountDownLatch llegada = new CountDownLatch(1);
        volatile boolean resultado;
    }

    private final Inventario inventario;
    private final String sedeLocal;
    private final Transporte transporte;
    private final long timeoutMs;
    private final ArbolAVL<Espera> pendientes = new ArbolAVL<>();

    /**
     * @param timeoutMs tiempo máximo de espera de la respuesta a una reserva remota
     */
    public ServicioMensajeria(Inventario inventario, Transporte transporte, long timeoutMs) {
        if (timeoutMs <= 0) {
            throw new IllegalArgumentException("El tiempo de espera debe ser positivo");
        }
        this.inventario = inventario;
        this.sedeLocal = inventario.sedeLocal();
        this.transporte = transporte;
        this.timeoutMs = timeoutMs;
    }

    /**
     * Conecta la sede: empieza a recibir, publica su inventario y pide el de las demás.
     * Debe llamarse una vez, al arrancar.
     */
    public void iniciar() throws IOException {
        transporte.iniciar(sedeLocal, this::recibir);
        inventario.setOyente(this::publicarCambio);
        inventario.publicarInventarioLocal();
        transporte.difundir(Mensaje.solicitudSync(sedeLocal));
    }

    public void cerrar() {
        inventario.setOyente(null);
        transporte.cerrar();
    }

    // ---- operaciones que usa pedidos ----

    /**
     * Aparta unidades para un pedido en la sede indicada (todo o nada). Devuelve false si la sede no
     * tiene disponibilidad, no respondió a tiempo o no se pudo enviar el mensaje.
     *
     * <p>Si devuelve false por falta de respuesta, la sede pudo haber reservado igual: al cancelar el
     * pedido hay que llamar {@link #liberarEn} también para esa sede (es seguro repetirlo).
     */
    public boolean reservarEn(String sede, String idPedido, String[] codigos, int[] cantidades) {
        exigirSede(sede);
        if (sede.equals(sedeLocal)) {
            return inventario.reservar(idPedido, codigos, cantidades);
        }
        String correlacion = UUID.randomUUID().toString();
        Espera espera = new Espera();
        synchronized (pendientes) {
            pendientes.insertar(correlacion, espera);
        }
        try {
            transporte.enviar(sede, Mensaje.reservar(sedeLocal, sede, idPedido, correlacion, codigos, cantidades));
            if (!espera.llegada.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                LOG.warning("La sede " + sede + " no respondió a tiempo la reserva del pedido " + idPedido);
                return false;
            }
            return espera.resultado;
        } catch (IOException e) {
            LOG.log(Level.WARNING, "No se pudo enviar la reserva del pedido " + idPedido + " a " + sede, e);
            return false;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            synchronized (pendientes) {
                pendientes.eliminar(correlacion);
            }
        }
    }

    /**
     * Convierte en venta la reserva del pedido en esa sede. En la sede local devuelve false si no había
     * reserva; en una remota devuelve true si el mensaje se envió (la sede lo aplica al recibirlo).
     */
    public boolean confirmarEn(String sede, String idPedido) {
        exigirSede(sede);
        if (sede.equals(sedeLocal)) {
            return inventario.confirmarReserva(idPedido);
        }
        return enviar(sede, Mensaje.confirmar(sedeLocal, sede, idPedido));
    }

    /** Igual que {@link #confirmarEn}, pero devuelve las unidades apartadas al inventario. */
    public boolean liberarEn(String sede, String idPedido) {
        exigirSede(sede);
        if (sede.equals(sedeLocal)) {
            return inventario.liberarReserva(idPedido);
        }
        return enviar(sede, Mensaje.liberar(sedeLocal, sede, idPedido));
    }

    private boolean enviar(String sede, Mensaje mensaje) {
        try {
            transporte.enviar(sede, mensaje);
            return true;
        } catch (IOException e) {
            LOG.log(Level.WARNING, "No se pudo enviar " + mensaje.tipo() + " a " + sede, e);
            return false;
        }
    }

    private void exigirSede(String sede) {
        String[] conocidas = inventario.sedes();
        for (String conocida : conocidas) {
            if (conocida.equals(sede)) {
                return;
            }
        }
        throw new IllegalArgumentException("Sede desconocida: " + sede);
    }

    // ---- mensajes salientes ----

    /** Se invoca cada vez que cambia la disponibilidad local de un producto. No lanza excepciones. */
    private void publicarCambio(String sede, Producto producto, int disponible) {
        try {
            transporte.difundir(Mensaje.sync(sede, producto, disponible));
        } catch (IOException | RuntimeException e) {
            LOG.log(Level.WARNING, "No se pudo publicar la disponibilidad de " + producto.codigo(), e);
        }
    }

    // ---- mensajes entrantes ----

    /** Procesa un mensaje recibido. Un mensaje inválido se registra y se ignora: no detiene a la sede. */
    private void recibir(Mensaje m) {
        try {
            switch (m.tipo()) {
                case SYNC -> inventario.aplicarCambioRemoto(m.origen(), m.producto(), m.disponible());
                case SYNC_SOLICITUD -> {
                    if (!m.origen().equals(sedeLocal)) {
                        inventario.publicarInventarioLocal();
                    }
                }
                case RESERVAR -> responderReserva(m);
                case RESPUESTA_RESERVA -> completarEspera(m);
                case CONFIRMAR -> inventario.confirmarReserva(m.idPedido());
                case LIBERAR -> inventario.liberarReserva(m.idPedido());
            }
        } catch (RuntimeException e) {
            LOG.log(Level.WARNING, "Se ignoró un mensaje " + m.tipo() + " de " + m.origen() + ": " + e.getMessage());
        }
    }

    private void responderReserva(Mensaje m) {
        boolean reservado;
        try {
            reservado = inventario.reservar(m.idPedido(), m.codigos(), m.cantidades());
        } catch (IllegalArgumentException | IllegalStateException e) {
            LOG.log(Level.INFO, "Reserva rechazada del pedido " + m.idPedido() + ": " + e.getMessage());
            reservado = false;
        }
        enviar(m.origen(), Mensaje.respuestaReserva(sedeLocal, m.origen(), m.idPedido(), m.correlacion(), reservado));
    }

    private void completarEspera(Mensaje m) {
        Espera espera;
        synchronized (pendientes) {
            espera = pendientes.buscar(m.correlacion());
        }
        if (espera == null) {
            return; // llegó tarde: ya se había dado por vencida
        }
        espera.resultado = m.resultado();
        espera.llegada.countDown();
    }
}

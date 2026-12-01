package convitec.pedidos;

import java.time.LocalDateTime;

/**
 * Pedido registrado en una sede. Guarda sus líneas con el precio del momento, la sede que surte cada
 * línea, el estado y, cuando se entrega, la fecha y el tiempo de traslado.
 *
 * <p>Solo {@link GestorPedidos} cambia el estado. Las consultas del gestor devuelven copias, así la
 * interfaz web nunca ve un pedido a medio actualizar ni puede modificarlo por accidente.
 */
public final class Pedido {

    private final String id;
    private final LocalDateTime fecha;
    private final String sedeRegistro;
    private final String destino;
    private final LineaPedido[] lineas;
    private EstadoPedido estado;
    private String motivo;
    private boolean confirmado;
    private LocalDateTime fechaEntrega;
    private long minutosTraslado;

    Pedido(String id, LocalDateTime fecha, String sedeRegistro, String destino, LineaPedido[] lineas) {
        this(id, fecha, sedeRegistro, destino, lineas, EstadoPedido.EN_PROCESO, "", false, null, -1);
    }

    /** Reconstruye un pedido tal como estaba guardado. */
    Pedido(String id, LocalDateTime fecha, String sedeRegistro, String destino, LineaPedido[] lineas,
            EstadoPedido estado, String motivo, boolean confirmado, LocalDateTime fechaEntrega, long minutosTraslado) {
        this.id = exigirTexto(id, "identificador");
        if (fecha == null) {
            throw new IllegalArgumentException("El pedido " + id + " no tiene fecha");
        }
        this.fecha = fecha;
        this.sedeRegistro = exigirTexto(sedeRegistro, "sede");
        this.destino = exigirTexto(destino, "destino");
        if (lineas == null || lineas.length == 0) {
            throw new IllegalArgumentException("El pedido " + id + " no tiene productos");
        }
        for (LineaPedido linea : lineas) {
            if (linea == null) {
                throw new IllegalArgumentException("El pedido " + id + " tiene una línea vacía");
            }
        }
        this.lineas = lineas.clone();
        if (estado == null) {
            throw new IllegalArgumentException("El pedido " + id + " no tiene estado");
        }
        if (estado == EstadoPedido.ENTREGADO && (fechaEntrega == null || minutosTraslado < 0)) {
            throw new IllegalArgumentException("El pedido entregado " + id + " no tiene fecha o tiempo de entrega");
        }
        this.estado = estado;
        this.motivo = motivo == null ? "" : motivo;
        this.confirmado = confirmado;
        this.fechaEntrega = fechaEntrega;
        this.minutosTraslado = minutosTraslado;
    }

    public String id() {
        return id;
    }

    /** Fecha y hora en que se registró. */
    public LocalDateTime fecha() {
        return fecha;
    }

    /** Sede que registró el pedido; de ahí sale el vehículo que lo entrega. */
    public String sedeRegistro() {
        return sedeRegistro;
    }

    /** Ubicación de entrega, con el nombre que usa el grafo de distribución. */
    public String destino() {
        return destino;
    }

    public LineaPedido[] lineas() {
        return lineas.clone();
    }

    public EstadoPedido estado() {
        return estado;
    }

    /** Explicación del rechazo, o texto vacío si no fue rechazado. */
    public String motivo() {
        return motivo;
    }

    /** Fecha de entrega, o null si todavía no se entregó. */
    public LocalDateTime fechaEntrega() {
        return fechaEntrega;
    }

    /** Minutos de traslado registrados al entregarlo, o -1 si todavía no se entregó. */
    public long minutosTraslado() {
        return minutosTraslado;
    }

    /** Suma de cantidad por precio unitario de todas las líneas, en colones. */
    public long monto() {
        long total = 0;
        for (LineaPedido linea : lineas) {
            total = Math.addExact(total, linea.subtotal());
        }
        return total;
    }

    /** Sedes que surten el pedido, sin repetir, en el orden en que aparecen en las líneas. */
    public String[] sedesProveedoras() {
        String[] sedes = new String[lineas.length];
        int cantidad = 0;
        for (LineaPedido linea : lineas) {
            if (posicion(sedes, cantidad, linea.sedeProveedora()) < 0) {
                sedes[cantidad++] = linea.sedeProveedora();
            }
        }
        String[] resultado = new String[cantidad];
        System.arraycopy(sedes, 0, resultado, 0, cantidad);
        return resultado;
    }

    /**
     * Monto de venta entre minutos de traslado (₡/min), para la consulta "peores pedidos". Un pedido
     * entregado en la misma ubicación de la sede (0 minutos) tiene rendimiento infinito.
     *
     * @throws IllegalStateException si el pedido no se ha entregado
     */
    public double rendimiento() {
        if (estado != EstadoPedido.ENTREGADO) {
            throw new IllegalStateException("El pedido " + id + " no se ha entregado");
        }
        return minutosTraslado == 0 ? Double.POSITIVE_INFINITY : (double) monto() / minutosTraslado;
    }

    @Override
    public String toString() {
        return id + " [" + estado + "] " + destino + " ₡" + monto();
    }

    // ---- solo para GestorPedidos y PersistenciaPedidos ----

    /** true cuando ya se enviaron las confirmaciones a las sedes proveedoras. */
    boolean confirmado() {
        return confirmado;
    }

    void aceptar() {
        exigirEstado(EstadoPedido.EN_PROCESO);
        estado = EstadoPedido.PENDIENTE;
    }

    void marcarConfirmado() {
        confirmado = true;
    }

    void rechazar(String motivo) {
        exigirEstado(EstadoPedido.EN_PROCESO);
        estado = EstadoPedido.RECHAZADO;
        this.motivo = motivo;
    }

    void entregar(LocalDateTime fechaEntrega, long minutosTraslado) {
        exigirEstado(EstadoPedido.PENDIENTE);
        estado = EstadoPedido.ENTREGADO;
        this.fechaEntrega = fechaEntrega;
        this.minutosTraslado = minutosTraslado;
    }

    /** Estado anterior, para deshacer un cambio si falla el guardado. */
    void restaurar(EstadoPedido estado, String motivo, boolean confirmado, LocalDateTime fechaEntrega,
            long minutosTraslado) {
        this.estado = estado;
        this.motivo = motivo;
        this.confirmado = confirmado;
        this.fechaEntrega = fechaEntrega;
        this.minutosTraslado = minutosTraslado;
    }

    Pedido copia() {
        return new Pedido(id, fecha, sedeRegistro, destino, lineas, estado, motivo, confirmado, fechaEntrega,
                minutosTraslado);
    }

    private void exigirEstado(EstadoPedido esperado) {
        if (estado != esperado) {
            throw new IllegalStateException("El pedido " + id + " está " + estado + ", se esperaba " + esperado);
        }
    }

    static int posicion(String[] textos, int cantidad, String buscado) {
        for (int i = 0; i < cantidad; i++) {
            if (textos[i].equals(buscado)) {
                return i;
            }
        }
        return -1;
    }

    private static String exigirTexto(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("El " + campo + " del pedido es obligatorio");
        }
        return valor.strip();
    }
}

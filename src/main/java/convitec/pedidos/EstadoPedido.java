package convitec.pedidos;

/**
 * Ciclo de vida de un pedido.
 *
 * <pre>
 *   EN_PROCESO ──► PENDIENTE ──► ENTREGADO
 *        │
 *        └──────► RECHAZADO
 * </pre>
 */
public enum EstadoPedido {
    /** Se están reservando las existencias y validando la ruta. Solo dura mientras se registra. */
    EN_PROCESO,
    /** Aceptado: existencias descontadas en las sedes proveedoras, falta entregarlo. */
    PENDIENTE,
    /** Entregado por el recorrido de distribución. Cuenta como venta de la sede. */
    ENTREGADO,
    /** No se pudo completar. No reserva ni descuenta nada; el motivo queda registrado. */
    RECHAZADO
}

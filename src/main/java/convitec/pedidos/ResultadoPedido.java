package convitec.pedidos;

/**
 * Respuesta al registrar un pedido: si se aceptó, el pedido (ya guardado en el historial) y un
 * mensaje listo para mostrar en la interfaz.
 */
public record ResultadoPedido(boolean aceptado, Pedido pedido, String mensaje) {
}

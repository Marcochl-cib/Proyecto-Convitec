package convitec.pedidos;

/**
 * Un producto dentro de un pedido. Guarda el nombre y el precio del momento en que se registró el
 * pedido, así el historial no cambia si después cambia el catálogo.
 *
 * @param codigo código del producto
 * @param nombre nombre del producto al registrar el pedido
 * @param cantidad unidades solicitadas (positiva)
 * @param precioUnitario precio en colones al registrar el pedido (positivo)
 * @param sedeProveedora código de la sede que surte esta línea
 */
public record LineaPedido(String codigo, String nombre, int cantidad, long precioUnitario, String sedeProveedora) {

    public LineaPedido {
        codigo = exigirTexto(codigo, "código");
        nombre = exigirTexto(nombre, "nombre");
        sedeProveedora = exigirTexto(sedeProveedora, "sede proveedora");
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad de " + codigo + " debe ser positiva");
        }
        if (precioUnitario <= 0) {
            throw new IllegalArgumentException("El precio de " + codigo + " debe ser positivo");
        }
    }

    /** Cantidad por precio unitario, en colones. */
    public long subtotal() {
        return Math.multiplyExact(precioUnitario, (long) cantidad);
    }

    private static String exigirTexto(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("El " + campo + " de la línea es obligatorio");
        }
        return valor.strip();
    }
}

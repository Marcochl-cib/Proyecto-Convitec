package convitec.pedidos;

/**
 * Lo que pedidos necesita del módulo de distribución (persona 4): saber si el vehículo de una sede
 * puede llegar al destino de un pedido.
 *
 * <p>Pedidos trabaja con los códigos de sede del inventario ({@code LIB}, {@code SJO}, ...), mientras
 * que el grafo usa los nombres de las ubicaciones del JSON de rutas. La implementación se encarga de
 * traducir el código de la sede al nombre de su vértice.
 *
 * <p>PENDIENTE: la implementación real ({@code ValidadorRutaGrafo}, sobre {@code GrafoDistribucion})
 * se escribe cuando el grafo esté en {@code src/main/java} con paquete. Mientras tanto se usa
 * {@link ValidadorRutaPendiente}. Ver docs/pedidos-pendientes.md.
 */
@FunctionalInterface
public interface ValidadorRuta {

    /**
     * @param codigoSede código de la sede que registra el pedido (de donde sale el vehículo)
     * @param destino nombre de la ubicación de entrega, tal como aparece en el grafo
     * @return true si existe un camino en el grafo entre la sede y el destino
     * @throws IllegalArgumentException si la sede o el destino no existen en el grafo
     */
    boolean esAlcanzable(String codigoSede, String destino);
}

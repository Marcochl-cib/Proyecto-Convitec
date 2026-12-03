package convitec.pedidos;

/**
 * Lo que pedidos necesita del módulo de distribución (persona 4): saber si el vehículo de una sede
 * puede llegar al destino de un pedido.
 *
 * <p>Pedidos trabaja con los códigos de sede del inventario ({@code LIB}, {@code SJO}, ...), que son
 * también los nombres de las sedes en el grafo de {@code datos/rutas.json}. La implementación que usa
 * el sistema es {@link ValidadorRutaGrafo}; en las pruebas se usan validadores falsos.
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

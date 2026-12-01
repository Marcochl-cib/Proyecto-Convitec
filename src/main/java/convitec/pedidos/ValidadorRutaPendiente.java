package convitec.pedidos;

import java.util.logging.Logger;

/**
 * PENDIENTE (persona 4): implementación temporal mientras {@code GrafoDistribucion} no se puede usar
 * desde Maven. Acepta cualquier destino no vacío y deja un aviso en el registro, para que el resto
 * del flujo de pedidos se pueda probar de punta a punta.
 *
 * <p>No usar en la defensa: con este validador un pedido de Liberia hacia Limón se aceptaría. Cuando
 * el grafo esté integrado, reemplazarlo por {@code ValidadorRutaGrafo} (ver docs/pedidos-pendientes.md).
 */
public final class ValidadorRutaPendiente implements ValidadorRuta {

    private static final Logger LOG = Logger.getLogger(ValidadorRutaPendiente.class.getName());

    @Override
    public boolean esAlcanzable(String codigoSede, String destino) {
        if (destino == null || destino.isBlank()) {
            throw new IllegalArgumentException("Ubicación desconocida: el destino está vacío");
        }
        LOG.warning("PENDIENTE: no hay grafo de distribución; se acepta la ruta " + codigoSede + " -> "
                + destino + " sin validarla");
        return true;
    }
}

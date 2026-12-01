package convitec.pedidos;

import convitec.distribucion.GrafoDistribucion;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ValidadorRutaGrafoTest {

    @Test
    void aceptaCartagoYLiberaLaReservaCuandoLibEsInalcanzable() throws IOException {
        RedDePrueba.Sede sede = new RedDePrueba().sede("SJO");
        sede.inventario.entradaExistencias("P001", 10);

        GrafoDistribucion grafo = GrafoDistribucion.cargar(Path.of("datos", "rutas.json"));
        GestorPedidos gestor = new GestorPedidos(
                sede.inventario, sede.mensajeria, new ValidadorRutaGrafo(grafo));

        ResultadoPedido aceptado = gestor.registrarPedido(
                "Cartago", new String[]{"P001"}, new int[]{3});
        assertTrue(aceptado.aceptado(), aceptado.mensaje());
        assertEquals(7, sede.existencias("P001"));

        ResultadoPedido rechazado = gestor.registrarPedido(
                "LIB", new String[]{"P001"}, new int[]{2});
        assertFalse(rechazado.aceptado(), rechazado.mensaje());
        assertEquals(7, sede.disponible("P001"));
        assertEquals(0, sede.reservado("P001"));
    }
}

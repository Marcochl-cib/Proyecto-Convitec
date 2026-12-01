package convitec.pedidos;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import org.junit.jupiter.api.Test;

class GestorPedidosTest {

    private final RedDePrueba red = new RedDePrueba();

    private static String[] codigos(String... codigos) {
        return codigos;
    }

    private static int[] cantidades(int... cantidades) {
        return cantidades;
    }

    // ---- pedidos aceptados ----

    @Test
    void unPedidoConExistenciasLocalesSeAceptaYDescuentaElInventario() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 10);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(3));

        assertTrue(resultado.aceptado(), resultado.mensaje());
        Pedido pedido = resultado.pedido();
        assertEquals(EstadoPedido.PENDIENTE, pedido.estado());
        assertEquals("SJO", pedido.sedeRegistro());
        assertEquals("Cartago", pedido.destino());
        assertEquals(RedDePrueba.AHORA, pedido.fecha());
        assertEquals(2100, pedido.monto());
        assertArrayEquals(new String[] {"SJO"}, pedido.sedesProveedoras());
        assertEquals(7, sanJose.existencias("P001"));
        assertEquals(0, sanJose.reservado("P001"));
        assertFalse(sanJose.inventario.tieneReserva(pedido.id()));
        assertEquals(1, sanJose.pedidos.pendientes().length);
    }

    @Test
    void liberiaPideUnProductoQueSoloTieneSanJoseYSeDescuentaAlla() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        RedDePrueba.Sede liberia = red.sede("LIB");
        sanJose.inventario.entradaExistencias("P002", 5);

        ResultadoPedido resultado = liberia.pedidos.registrarPedido("Cañas", codigos("P002"), cantidades(2));

        assertTrue(resultado.aceptado(), resultado.mensaje());
        assertArrayEquals(new String[] {"SJO"}, resultado.pedido().sedesProveedoras());
        assertEquals("SJO", resultado.pedido().lineas()[0].sedeProveedora());
        assertEquals(3, sanJose.existencias("P002"));
        assertEquals(0, sanJose.reservado("P002"));
        assertEquals(3, liberia.inventario.disponibilidadGlobal("P002").disponibleEn("SJO"));
    }

    @Test
    void unPedidoPuedeUsarVariasSedes() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        sanJose.inventario.entradaExistencias("P001", 4);
        alajuela.inventario.entradaExistencias("P003", 6);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Heredia",
                codigos("P001", "P003"), cantidades(4, 1));

        assertTrue(resultado.aceptado(), resultado.mensaje());
        assertArrayEquals(new String[] {"SJO", "ALA"}, resultado.pedido().sedesProveedoras());
        assertEquals(0, sanJose.existencias("P001"));
        assertEquals(5, alajuela.existencias("P003"));
        assertEquals(4 * 700 + 4200, resultado.pedido().monto());
    }

    @Test
    void prefiereLaSedeLocalAunqueOtraTengaMasUnidades() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        sanJose.inventario.entradaExistencias("P001", 3);
        alajuela.inventario.entradaExistencias("P001", 50);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(3));

        assertArrayEquals(new String[] {"SJO"}, resultado.pedido().sedesProveedoras());
        assertEquals(50, alajuela.existencias("P001"));
    }

    @Test
    void siLaLocalNoAlcanzaEligeLaSedeConMasUnidades() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        RedDePrueba.Sede limon = red.sede("LIM");
        sanJose.inventario.entradaExistencias("P001", 1);
        alajuela.inventario.entradaExistencias("P001", 6);
        limon.inventario.entradaExistencias("P001", 9);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(5));

        assertTrue(resultado.aceptado(), resultado.mensaje());
        assertArrayEquals(new String[] {"LIM"}, resultado.pedido().sedesProveedoras());
        assertEquals(4, limon.existencias("P001"));
        assertEquals(6, alajuela.existencias("P001"));
        assertEquals(1, sanJose.existencias("P001"));
    }

    @Test
    void losCodigosRepetidosSeSumanEnUnaSolaLinea() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 10);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cartago",
                codigos("P001", " P001 "), cantidades(2, 3));

        assertEquals(1, resultado.pedido().lineas().length);
        assertEquals(5, resultado.pedido().lineas()[0].cantidad());
        assertEquals(5, sanJose.existencias("P001"));
    }

    @Test
    void elPedidoGuardaElNombreYPrecioDelMomento() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P003", 2);

        LineaPedido linea = sanJose.pedidos.registrarPedido("Cartago", codigos("P003"), cantidades(2))
                .pedido().lineas()[0];

        assertEquals("Café", linea.nombre());
        assertEquals(4200, linea.precioUnitario());
        assertEquals(8400, linea.subtotal());
    }

    // ---- pedidos rechazados ----

    @Test
    void sinExistenciasEnNingunaSedeSeRechazaSinReservarNada() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        sanJose.inventario.entradaExistencias("P001", 2);
        alajuela.inventario.entradaExistencias("P001", 3);
        sanJose.inventario.entradaExistencias("P002", 10);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cartago",
                codigos("P002", "P001"), cantidades(1, 4));

        assertFalse(resultado.aceptado());
        assertEquals(EstadoPedido.RECHAZADO, resultado.pedido().estado());
        assertTrue(resultado.mensaje().contains("Agua"), resultado.mensaje());
        assertTrue(resultado.mensaje().contains("lo máximo en una sede es 3"), resultado.mensaje());
        assertEquals(10, sanJose.disponible("P002"));
        assertEquals(2, sanJose.disponible("P001"));
        assertEquals(3, alajuela.disponible("P001"));
        assertEquals(0, sanJose.pedidos.pendientes().length);
        assertEquals(1, sanJose.pedidos.historial().length);
    }

    @Test
    void liberiaNoPuedeEntregarFueraDeGuanacasteYSeLiberanTodasLasReservas() throws IOException {
        RedDePrueba.Sede liberia = red.sede("LIB");
        RedDePrueba.Sede sanJose = red.sede("SJO");
        liberia.inventario.entradaExistencias("P001", 5);
        sanJose.inventario.entradaExistencias("P002", 5);

        ResultadoPedido resultado = liberia.pedidos.registrarPedido("Limón",
                codigos("P001", "P002"), cantidades(2, 2));

        assertFalse(resultado.aceptado());
        assertTrue(resultado.mensaje().contains("no existe una ruta de entrega desde la sede LIB hasta Limón"),
                resultado.mensaje());
        assertTrue(resultado.pedido().motivo().startsWith("No existe una ruta"));
        assertFalse(liberia.inventario.tieneReserva(resultado.pedido().id()));
        assertFalse(sanJose.inventario.tieneReserva(resultado.pedido().id()));
        assertEquals(5, liberia.existencias("P001"));
        assertEquals(5, liberia.disponible("P001"));
        assertEquals(5, sanJose.disponible("P002"));
        assertEquals(5, liberia.inventario.disponibilidadGlobal("P002").disponibleEn("SJO"));
    }

    @Test
    void unaSedeDelValleNoPuedeEntregarEnGuanacaste() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 5);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cañas", codigos("P001"), cantidades(1));

        assertFalse(resultado.aceptado());
        assertEquals(5, sanJose.disponible("P001"));
    }

    @Test
    void unDestinoDesconocidoSeRechazaYLiberaLasReservas() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 5);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Narnia", codigos("P001"), cantidades(1));

        assertFalse(resultado.aceptado());
        assertTrue(resultado.mensaje().contains("Ubicación desconocida: Narnia"), resultado.mensaje());
        assertEquals(5, sanJose.disponible("P001"));
    }

    @Test
    void siUnaSedeRemotaYaNoTieneExistenciasSeLiberanLasDemasReservas() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        sanJose.inventario.entradaExistencias("P001", 5);
        alajuela.inventario.entradaExistencias("P002", 2);
        // La copia global de San José está desactualizada: cree que Alajuela tiene 40.
        sanJose.inventario.aplicarCambioRemoto("ALA", RedDePrueba.GALLETAS, 40);

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Heredia",
                codigos("P001", "P002"), cantidades(3, 10));

        assertFalse(resultado.aceptado());
        assertTrue(resultado.mensaje().contains("la sede ALA no pudo apartar"), resultado.mensaje());
        assertFalse(sanJose.inventario.tieneReserva(resultado.pedido().id()));
        assertEquals(5, sanJose.disponible("P001"));
        assertEquals(2, alajuela.disponible("P002"));
    }

    @Test
    void siUnaSedeNoRespondeElPedidoSeRechazaYSeLiberaLoLocal() throws IOException {
        RedDePrueba.Sede sanJose = red.new Sede("SJO", 200);
        RedDePrueba.Sede limon = red.sede("LIM");
        sanJose.inventario.entradaExistencias("P001", 5);
        limon.inventario.entradaExistencias("P003", 5);
        red.red.desconectar("LIM");

        ResultadoPedido resultado = sanJose.pedidos.registrarPedido("Cartago",
                codigos("P001", "P003"), cantidades(1, 1));

        assertFalse(resultado.aceptado());
        assertEquals(5, sanJose.disponible("P001"));
        assertFalse(sanJose.inventario.tieneReserva(resultado.pedido().id()));
    }

    // ---- entradas inválidas ----

    @Test
    void lasEntradasInvalidasLanzanExcepcionYNoSeRegistran() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 5);
        GestorPedidos pedidos = sanJose.pedidos;

        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido(" ", codigos("P001"), cantidades(1)));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido(null, codigos("P001"), cantidades(1)));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido("Cartago", codigos(), cantidades()));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido("Cartago", null, null));
        assertThrows(IllegalArgumentException.class,
                () -> pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(1, 2)));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(0)));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(-2)));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido("Cartago", codigos(""), cantidades(1)));
        assertThrows(IllegalArgumentException.class, () -> pedidos.registrarPedido("Cartago", codigos("P999"), cantidades(1)));

        assertEquals(0, pedidos.historial().length);
        assertEquals(5, sanJose.disponible("P001"));
    }

    @Test
    void elGestorExigeSusDependencias() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        assertThrows(IllegalArgumentException.class,
                () -> new GestorPedidos(sanJose.inventario, sanJose.mensajeria, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GestorPedidos(null, sanJose.mensajeria, RedDePrueba.GRAFO_ENUNCIADO));
    }

    // ---- historial y consultas ----

    @Test
    void losIdsSonUnicosYElHistorialSaleEnOrdenDeRegistro() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 100);
        for (int i = 0; i < 12; i++) {
            sanJose.pedidos.registrarPedido(i % 3 == 0 ? "Cañas" : "Cartago", codigos("P001"), cantidades(1));
        }

        Pedido[] historial = sanJose.pedidos.historial();

        assertEquals(12, historial.length);
        assertEquals("SJO-000001", historial[0].id());
        assertEquals("SJO-000012", historial[11].id());
        assertEquals(EstadoPedido.RECHAZADO, historial[0].estado());
        assertEquals(EstadoPedido.PENDIENTE, historial[1].estado());
        assertEquals(8, sanJose.pedidos.pendientes().length);
        assertEquals(92, sanJose.disponible("P001"));
    }

    @Test
    void buscarDevuelveElPedidoONull() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 5);
        String id = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(1)).pedido().id();

        assertEquals(id, sanJose.pedidos.buscar(" " + id + " ").id());
        assertNull(sanJose.pedidos.buscar("SJO-999999"));
        assertNull(sanJose.pedidos.buscar(""));
        assertNull(sanJose.pedidos.buscar(null));
    }

    @Test
    void lasConsultasEnUnaSedeSinPedidosDevuelvenArreglosVacios() throws IOException {
        GestorPedidos pedidos = red.sede("SJO").pedidos;

        assertEquals(0, pedidos.historial().length);
        assertEquals(0, pedidos.pendientes().length);
        assertEquals(0, pedidos.entregados().length);
        assertEquals(0, pedidos.destinosPendientes().length);
        assertEquals(0, pedidos.pendientesHacia("Cartago").length);
        assertEquals(0, pedidos.recuperarPedidosInterrumpidos());
    }

    // ---- entregas ----

    @Test
    void marcarEntregadoLoPasaAlHistorialDeVentas() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 10);
        Pedido pedido = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(6)).pedido();

        Pedido entregado = sanJose.pedidos.marcarEntregado(pedido.id(), 45);

        assertEquals(EstadoPedido.ENTREGADO, entregado.estado());
        assertEquals(RedDePrueba.AHORA, entregado.fechaEntrega());
        assertEquals(45, entregado.minutosTraslado());
        assertEquals(4200.0 / 45, entregado.rendimiento(), 1e-9);
        assertEquals(0, sanJose.pedidos.pendientes().length);
        assertEquals(1, sanJose.pedidos.entregados().length);
        assertEquals(4, sanJose.existencias("P001"), "entregar no vuelve a descontar");
        // Las copias que ya tenía la interfaz no cambian.
        assertEquals(EstadoPedido.PENDIENTE, pedido.estado());
    }

    @Test
    void marcarEntregadoValidaElPedidoYLosMinutos() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 10);
        String aceptado = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(1)).pedido().id();
        String rechazado = sanJose.pedidos.registrarPedido("Cañas", codigos("P001"), cantidades(1)).pedido().id();
        GestorPedidos pedidos = sanJose.pedidos;

        assertThrows(IllegalArgumentException.class, () -> pedidos.marcarEntregado("SJO-999999", 10));
        assertThrows(IllegalArgumentException.class, () -> pedidos.marcarEntregado(null, 10));
        assertThrows(IllegalArgumentException.class, () -> pedidos.marcarEntregado(aceptado, -1));
        assertThrows(IllegalStateException.class, () -> pedidos.marcarEntregado(rechazado, 10));
        pedidos.marcarEntregado(aceptado, 10);
        assertThrows(IllegalStateException.class, () -> pedidos.marcarEntregado(aceptado, 10));
        assertEquals(1, pedidos.entregados().length);
    }

    @Test
    void distribucionRecibeLosDestinosSinRepetirYLosPedidosDeCadaParada() throws IOException {
        RedDePrueba.Sede sanJose = red.sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 20);
        String primero = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(1)).pedido().id();
        sanJose.pedidos.registrarPedido("Heredia", codigos("P001"), cantidades(1));
        String tercero = sanJose.pedidos.registrarPedido("Cartago", codigos("P001"), cantidades(1)).pedido().id();
        sanJose.pedidos.registrarPedido("Limón", codigos("P001"), cantidades(1));

        assertArrayEquals(new String[] {"Cartago", "Heredia", "Limón"}, sanJose.pedidos.destinosPendientes());
        Pedido[] cartago = sanJose.pedidos.pendientesHacia("Cartago");
        assertEquals(2, cartago.length);
        assertEquals(primero, cartago[0].id());
        assertEquals(tercero, cartago[1].id());

        sanJose.pedidos.marcarEntregado(primero, 45);
        sanJose.pedidos.marcarEntregado(tercero, 45);
        assertArrayEquals(new String[] {"Heredia", "Limón"}, sanJose.pedidos.destinosPendientes());
    }
}

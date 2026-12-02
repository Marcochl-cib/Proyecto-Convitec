package convitec.ventas;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import convitec.inventario.Inventario;
import convitec.inventario.Producto;
import convitec.mensajeria.RedMemoria;
import convitec.mensajeria.ServicioMensajeria;
import convitec.pedidos.GestorPedidos;
import convitec.pedidos.Pedido;
import convitec.ventas.EstadisticasVentas.ProductoEstrella;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Producto estrella y peores pedidos con pedidos reales de una sede (sin RabbitMQ). */
class EstadisticasVentasTest {

    private static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};

    private GestorPedidos pedidos;

    @BeforeEach
    void preparar() throws Exception {
        Inventario inventario = new Inventario(SEDES, "SJO");
        inventario.agregarProducto(new Producto("P001", "Agua", "Agua", "Bebidas", 700));
        inventario.agregarProducto(new Producto("P002", "Galletas", "Galletas", "Snacks", 1200));
        inventario.agregarProducto(new Producto("P003", "Café", "Café", "Bebidas", 4200));
        for (String codigo : new String[] {"P001", "P002", "P003"}) {
            inventario.entradaExistencias(codigo, 100);
        }
        ServicioMensajeria mensajeria = new ServicioMensajeria(inventario, new RedMemoria(SEDES).crear("SJO"), 1000);
        mensajeria.iniciar();
        pedidos = new GestorPedidos(inventario, mensajeria, (sede, destino) -> true);
    }

    /** Registra un pedido de un solo producto y lo entrega con esos minutos. */
    private String vender(String codigo, int cantidad, long minutos) {
        String id = pedidos.registrarPedido("Cartago", new String[] {codigo}, new int[] {cantidad}).pedido().id();
        pedidos.marcarEntregado(id, minutos);
        return id;
    }

    @Test
    void sinVentasNoHayEstrellaNiPeores() {
        Pedido[] ninguno = pedidos.entregados();

        assertNull(EstadisticasVentas.productoEstrella(ninguno));
        assertEquals(0, EstadisticasVentas.peoresPedidos(ninguno, 5).length);
        assertEquals(0, EstadisticasVentas.ingresosTotales(ninguno));
        assertEquals(0, EstadisticasVentas.unidadesTotales(ninguno));
    }

    @Test
    void elProductoEstrellaEsElDeMasIngresosAunqueVendaMenosUnidades() {
        vender("P001", 10, 20); // Agua: 7 000
        vender("P001", 1, 20);  // Agua: +700 = 7 700 con 11 unidades
        vender("P003", 2, 60);  // Café: 8 400 con 2 unidades
        vender("P002", 5, 30);  // Galletas: 6 000

        ProductoEstrella estrella = EstadisticasVentas.productoEstrella(pedidos.entregados());

        assertEquals("P003", estrella.codigo());
        assertEquals("Café", estrella.nombre());
        assertEquals(2, estrella.unidades());
        assertEquals(8400, estrella.ingresos());
    }

    @Test
    void unEmpateDeIngresosGanaElCodigoMenor() {
        vender("P003", 1, 10); // 4 200
        vender("P001", 6, 10); // 4 200

        assertEquals("P001", EstadisticasVentas.productoEstrella(pedidos.entregados()).codigo());
    }

    @Test
    void losPedidosSinEntregarNoCuentan() {
        pedidos.registrarPedido("Cartago", new String[] {"P003"}, new int[] {50}); // pendiente
        vender("P002", 1, 10);

        assertEquals("P002", EstadisticasVentas.productoEstrella(pedidos.entregados()).codigo());
        assertEquals(1200, EstadisticasVentas.ingresosTotales(pedidos.entregados()));
    }

    @Test
    void totalesSumanTodosLosPedidos() {
        vender("P001", 10, 20);
        vender("P003", 2, 60);

        assertEquals(12, EstadisticasVentas.unidadesTotales(pedidos.entregados()));
        assertEquals(7000 + 8400, EstadisticasVentas.ingresosTotales(pedidos.entregados()));
    }

    @Test
    void losPeoresPedidosVanDelMenorRendimientoAlMayor() {
        String a = vender("P001", 10, 10); // 7 000 / 10 = 700
        String b = vender("P003", 2, 60);  // 8 400 / 60 = 140
        String c = vender("P002", 5, 20);  // 6 000 / 20 = 300

        Pedido[] peores = EstadisticasVentas.peoresPedidos(pedidos.entregados(), 2);

        assertArrayEquals(new String[] {b, c}, ids(peores));
        assertArrayEquals(new String[] {b, c, a}, ids(EstadisticasVentas.peoresPedidos(pedidos.entregados(), 3)));
    }

    @Test
    void pedirMasQueLosQueHayDevuelveTodos() {
        String a = vender("P001", 1, 5);

        assertArrayEquals(new String[] {a}, ids(EstadisticasVentas.peoresPedidos(pedidos.entregados(), 10)));
        assertEquals(0, EstadisticasVentas.peoresPedidos(pedidos.entregados(), 0).length);
    }

    @Test
    void unTrasladoDeCeroMinutosEsElMejorRendimiento() {
        String inmediato = vender("P003", 10, 0); // sin traslado: infinito
        String lento = vender("P001", 1, 90);     // 700 / 90

        assertArrayEquals(new String[] {lento, inmediato},
                ids(EstadisticasVentas.peoresPedidos(pedidos.entregados(), 2)));
    }

    @Test
    void conRendimientoIgualVaPrimeroElIdMenor() {
        String primero = vender("P001", 1, 10);
        String segundo = vender("P001", 1, 10);

        assertArrayEquals(new String[] {primero, segundo},
                ids(EstadisticasVentas.peoresPedidos(pedidos.entregados(), 2)));
        assertArrayEquals(new String[] {primero},
                ids(EstadisticasVentas.peoresPedidos(pedidos.entregados(), 1)));
    }

    @Test
    void laCantidadNegativaSeRechaza() {
        assertThrows(IllegalArgumentException.class,
                () -> EstadisticasVentas.peoresPedidos(pedidos.entregados(), -1));
    }

    private static String[] ids(Pedido[] lista) {
        String[] ids = new String[lista.length];
        for (int i = 0; i < lista.length; i++) {
            ids[i] = lista[i].id();
        }
        return ids;
    }
}

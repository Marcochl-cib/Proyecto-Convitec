package convitec.pedidos;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;

class PedidoTest {

    private static final LocalDateTime FECHA = LocalDateTime.of(2026, 12, 1, 11, 0);

    private static Pedido pedido(LineaPedido... lineas) {
        return new Pedido("SJO-000001", FECHA, "SJO", "Cartago", lineas);
    }

    @Test
    void elMontoSumaCantidadPorPrecioDeCadaLinea() {
        Pedido pedido = pedido(new LineaPedido("P001", "Agua", 3, 700, "SJO"),
                new LineaPedido("P002", "Galletas", 2, 1200, "ALA"));

        assertEquals(4500, pedido.monto());
    }

    @Test
    void lasSedesProveedorasNoSeRepiten() {
        Pedido pedido = pedido(new LineaPedido("P001", "Agua", 1, 700, "ALA"),
                new LineaPedido("P002", "Galletas", 1, 1200, "SJO"),
                new LineaPedido("P003", "Café", 1, 4200, "ALA"));

        assertArrayEquals(new String[] {"ALA", "SJO"}, pedido.sedesProveedoras());
    }

    @Test
    void elRendimientoEsMontoEntreMinutos() {
        Pedido pedido = pedido(new LineaPedido("P001", "Agua", 3, 700, "SJO"));
        assertThrows(IllegalStateException.class, pedido::rendimiento);

        pedido.aceptar();
        pedido.entregar(FECHA, 30);

        assertEquals(70.0, pedido.rendimiento(), 1e-9);
    }

    @Test
    void entregarEnLaMismaSedeTieneRendimientoInfinito() {
        Pedido pedido = pedido(new LineaPedido("P001", "Agua", 1, 700, "SJO"));
        pedido.aceptar();
        pedido.entregar(FECHA, 0);

        assertTrue(Double.isInfinite(pedido.rendimiento()));
    }

    @Test
    void soloSePermitenLasTransicionesDelCicloDeVida() {
        Pedido pedido = pedido(new LineaPedido("P001", "Agua", 1, 700, "SJO"));
        assertThrows(IllegalStateException.class, () -> pedido.entregar(FECHA, 5));
        pedido.rechazar("Sin ruta.");
        assertThrows(IllegalStateException.class, pedido::aceptar);
        assertThrows(IllegalStateException.class, () -> pedido.rechazar("otra vez"));
        assertEquals(EstadoPedido.RECHAZADO, pedido.estado());
        assertEquals("Sin ruta.", pedido.motivo());
    }

    @Test
    void unPedidoInvalidoNoSeConstruye() {
        LineaPedido agua = new LineaPedido("P001", "Agua", 1, 700, "SJO");
        assertThrows(IllegalArgumentException.class, () -> pedido());
        assertThrows(IllegalArgumentException.class, () -> pedido((LineaPedido) null));
        assertThrows(IllegalArgumentException.class, () -> new Pedido(" ", FECHA, "SJO", "Cartago", new LineaPedido[] {agua}));
        assertThrows(IllegalArgumentException.class, () -> new Pedido("X-1", null, "SJO", "Cartago", new LineaPedido[] {agua}));
        assertThrows(IllegalArgumentException.class, () -> new Pedido("X-1", FECHA, "SJO", "", new LineaPedido[] {agua}));
        assertThrows(IllegalArgumentException.class, () -> new LineaPedido("P001", "Agua", 0, 700, "SJO"));
        assertThrows(IllegalArgumentException.class, () -> new LineaPedido("P001", "Agua", 1, 0, "SJO"));
        assertThrows(IllegalArgumentException.class, () -> new LineaPedido("P001", "Agua", 1, 700, " "));
    }

    @Test
    void lasLineasDevueltasSonUnaCopia() {
        Pedido pedido = pedido(new LineaPedido("P001", "Agua", 1, 700, "SJO"));
        pedido.lineas()[0] = new LineaPedido("P999", "Otro", 9, 9, "LIM");

        assertEquals("P001", pedido.lineas()[0].codigo());
    }
}

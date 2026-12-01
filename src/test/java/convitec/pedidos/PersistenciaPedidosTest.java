package convitec.pedidos;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PersistenciaPedidosTest {

    @TempDir
    Path carpeta;

    private final RedDePrueba red = new RedDePrueba();

    /** San José con inventario en memoria y pedidos guardados en la carpeta temporal. */
    private RedDePrueba.Sede sanJose(ValidadorRuta validador) throws IOException {
        RedDePrueba.Sede sede = red.sede("SJO");
        sede.pedidos = new GestorPedidos(sede.inventario, sede.mensajeria, validador, carpeta, RedDePrueba.RELOJ);
        return sede;
    }

    /** Simula reiniciar la sede: un gestor nuevo que lee el mismo archivo. */
    private GestorPedidos reiniciar(RedDePrueba.Sede sede, ValidadorRuta validador) {
        return new GestorPedidos(sede.inventario, sede.mensajeria, validador, carpeta, RedDePrueba.RELOJ);
    }

    private void escribir(String json) throws IOException {
        Files.writeString(carpeta.resolve("pedidos.json"), json, StandardCharsets.UTF_8);
    }

    private static String pedido(String id, String estado, int confirmado, String sede) {
        return "{\"tipo\": \"pedido\", \"id\": \"" + id + "\", \"fecha\": \"2026-12-01T10:00\", \"sede\": \"SJO\","
                + " \"destino\": \"Cartago\", \"estado\": \"" + estado + "\", \"motivo\": \"\", \"confirmado\": "
                + confirmado + ", \"fechaEntrega\": \"\", \"minutos\": -1},\n"
                + "{\"tipo\": \"linea\", \"pedido\": \"" + id + "\", \"codigo\": \"P001\", \"nombre\": \"Agua\","
                + " \"cantidad\": 3, \"precio\": 700, \"sede\": \"" + sede + "\"}";
    }

    @Test
    void unaCarpetaSinArchivoEmpiezaSinPedidos() throws IOException {
        GestorPedidos pedidos = sanJose(RedDePrueba.GRAFO_ENUNCIADO).pedidos;

        assertEquals(0, pedidos.historial().length);
        assertFalse(Files.exists(carpeta.resolve("pedidos.json")));
    }

    @Test
    void alReiniciarSeReconstruyenHistorialPendientesYContador() throws IOException {
        ValidadorRuta todoAlcanzable = (sede, destino) -> true;
        RedDePrueba.Sede sede = sanJose(todoAlcanzable);
        sede.inventario.entradaExistencias("P001", 20);
        sede.inventario.entradaExistencias("P003", 1);
        String entregado = sede.pedidos.registrarPedido("Cartago", new String[] {"P001", "P003"},
                new int[] {2, 1}).pedido().id();
        sede.pedidos.registrarPedido("Plaza \"La Ñ\"\nnorte", new String[] {"P001"}, new int[] {1});
        sede.pedidos.registrarPedido("Heredia", new String[] {"P003"}, new int[] {5});
        sede.pedidos.marcarEntregado(entregado, 45);

        GestorPedidos reiniciado = reiniciar(sede, todoAlcanzable);

        Pedido[] historial = reiniciado.historial();
        assertEquals(3, historial.length);
        assertEquals(EstadoPedido.ENTREGADO, historial[0].estado());
        assertEquals(45, historial[0].minutosTraslado());
        assertEquals(RedDePrueba.AHORA, historial[0].fechaEntrega());
        assertEquals(2 * 700 + 4200, historial[0].monto());
        assertEquals("Café", historial[0].lineas()[1].nombre());
        assertEquals("Plaza \"La Ñ\"\nnorte", historial[1].destino());
        assertEquals(EstadoPedido.PENDIENTE, historial[1].estado());
        assertEquals(EstadoPedido.RECHAZADO, historial[2].estado());
        assertTrue(historial[2].motivo().contains("Café"), historial[2].motivo());
        assertEquals(1, reiniciado.pendientes().length);
        assertEquals(1, reiniciado.entregados().length);
        assertEquals(0, reiniciado.recuperarPedidosInterrumpidos());

        String siguiente = reiniciado.registrarPedido("Cartago", new String[] {"P001"}, new int[] {1}).pedido().id();
        assertEquals("SJO-000004", siguiente);
    }

    @Test
    void unPedidoInterrumpidoAlReservarSeLiberaYSeRechazaAlRecuperar() throws IOException {
        RedDePrueba.Sede sede = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        sede.inventario.entradaExistencias("P001", 10);
        alajuela.inventario.entradaExistencias("P001", 10);
        // La sede se cayó con dos pedidos a medias: uno surtido por San José y otro por Alajuela.
        sede.inventario.reservar("SJO-000007", new String[] {"P001"}, new int[] {3});
        alajuela.inventario.reservar("SJO-000008", new String[] {"P001"}, new int[] {3});
        escribir("[\n" + pedido("SJO-000007", "EN_PROCESO", 0, "SJO") + ",\n"
                + pedido("SJO-000007", "EN_PROCESO", 0, "ALA").replace("SJO-000007", "SJO-000008") + "\n]");

        GestorPedidos pedidos = reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO);
        assertEquals(2, pedidos.recuperarPedidosInterrumpidos());

        assertEquals(EstadoPedido.RECHAZADO, pedidos.buscar("SJO-000007").estado());
        assertFalse(sede.inventario.tieneReserva("SJO-000007"));
        assertEquals(10, sede.disponible("P001"));
        assertEquals(EstadoPedido.RECHAZADO, pedidos.buscar("SJO-000008").estado());
        assertFalse(alajuela.inventario.tieneReserva("SJO-000008"));
        assertEquals(10, alajuela.disponible("P001"));
        // El rechazo queda guardado: al reiniciar otra vez no hay nada que recuperar.
        assertEquals(0, reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO).recuperarPedidosInterrumpidos());
        assertEquals("SJO-000009", pedidos.registrarPedido("Cartago", new String[] {"P001"}, new int[] {1})
                .pedido().id());
    }

    @Test
    void unPedidoAceptadoSinConfirmarSeConfirmaAlRecuperar() throws IOException {
        RedDePrueba.Sede sede = red.sede("SJO");
        RedDePrueba.Sede alajuela = red.sede("ALA");
        alajuela.inventario.entradaExistencias("P001", 10);
        // La sede se cayó después de guardar el pedido como aceptado, antes de confirmar en Alajuela.
        alajuela.inventario.reservar("SJO-000001", new String[] {"P001"}, new int[] {3});
        escribir("[\n" + pedido("SJO-000001", "PENDIENTE", 0, "ALA") + "\n]");

        GestorPedidos pedidos = reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO);
        assertEquals(1, pedidos.recuperarPedidosInterrumpidos());

        assertFalse(alajuela.inventario.tieneReserva("SJO-000001"));
        assertEquals(7, alajuela.existencias("P001"));
        assertEquals(EstadoPedido.PENDIENTE, pedidos.buscar("SJO-000001").estado());
        assertEquals(0, reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO).recuperarPedidosInterrumpidos());
    }

    @Test
    void siNoSePudoEnviarUnaConfirmacionSeReintentaAlReiniciar() throws IOException {
        RedDePrueba.Sede sede = sanJose(RedDePrueba.GRAFO_ENUNCIADO);
        RedDePrueba.Sede alajuela = red.sede("ALA");
        alajuela.inventario.entradaExistencias("P001", 10);
        // RabbitMQ deja de funcionar justo después de reservar: la confirmación no se puede enviar.
        ValidadorRuta seCaeLaRed = (codigoSede, destino) -> {
            sede.mensajeria.cerrar();
            return true;
        };
        sede.pedidos = reiniciar(sede, seCaeLaRed);

        ResultadoPedido resultado = sede.pedidos.registrarPedido("Cartago", new String[] {"P001"}, new int[] {4});

        assertTrue(resultado.aceptado(), resultado.mensaje());
        assertTrue(alajuela.inventario.tieneReserva(resultado.pedido().id()), "sigue apartado, sin descontar");
        assertEquals(10, alajuela.existencias("P001"));

        sede.mensajeria.iniciar(); // la sede se reinicia con la red funcionando
        assertEquals(1, reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO).recuperarPedidosInterrumpidos());

        assertFalse(alajuela.inventario.tieneReserva(resultado.pedido().id()));
        assertEquals(6, alajuela.existencias("P001"));
        assertEquals(0, reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO).recuperarPedidosInterrumpidos());
    }

    @Test
    void unArchivoCorruptoOInconsistenteSeRechazaConUnMensajeClaro() throws IOException {
        RedDePrueba.Sede sede = red.sede("SJO");
        String[] invalidos = {
            "[{\"tipo\": \"pedido\"",
            "[" + pedido("SJO-000001", "VOLANDO", 1, "SJO") + "]",
            "[{\"tipo\": \"linea\", \"pedido\": \"SJO-000001\", \"codigo\": \"P001\", \"nombre\": \"Agua\","
                + " \"cantidad\": 3, \"precio\": 700, \"sede\": \"SJO\"}]",
            "[" + pedido("SJO-000001", "PENDIENTE", 1, "SJO").replace("\"pedido\": \"SJO-000001\"",
                    "\"pedido\": \"SJO-000002\"") + "]",
            "[" + pedido("SJO-000001", "PENDIENTE", 1, "SJO") + ",\n" + pedido("SJO-000001", "PENDIENTE", 1, "SJO") + "]",
            "[" + pedido("SJO-000001", "PENDIENTE", 1, "SJO").replace("\"cantidad\": 3", "\"cantidad\": 0") + "]",
            "[" + pedido("SJO-000001", "ENTREGADO", 1, "SJO") + "]",
            "[" + pedido("SJO-000001", "PENDIENTE", 1, "SJO").replace("2026-12-01T10:00", "ayer") + "]",
            "[" + pedido("SJO-ABC", "PENDIENTE", 1, "SJO") + "]",
        };
        for (String json : invalidos) {
            escribir(json);
            IllegalStateException error = assertThrows(IllegalStateException.class,
                    () -> reiniciar(sede, RedDePrueba.GRAFO_ENUNCIADO));
            assertTrue(error.getMessage().contains("pedidos"), error.getMessage());
        }
    }

    @Test
    void siNoSePuedeGuardarElPedidoNoSeReservaNada() throws IOException {
        RedDePrueba.Sede sede = sanJose(RedDePrueba.GRAFO_ENUNCIADO);
        sede.inventario.entradaExistencias("P001", 10);
        Files.createDirectory(carpeta.resolve("pedidos.json.tmp")); // el guardado atómico va a fallar

        assertThrows(UncheckedIOException.class,
                () -> sede.pedidos.registrarPedido("Cartago", new String[] {"P001"}, new int[] {2}));

        assertEquals(0, sede.pedidos.historial().length);
        assertEquals(10, sede.disponible("P001"));
    }

    @Test
    void siNoSePuedeGuardarUnaEntregaElPedidoSiguePendiente() throws IOException {
        RedDePrueba.Sede sede = sanJose(RedDePrueba.GRAFO_ENUNCIADO);
        sede.inventario.entradaExistencias("P001", 10);
        String id = sede.pedidos.registrarPedido("Cartago", new String[] {"P001"}, new int[] {2}).pedido().id();
        Files.createDirectory(carpeta.resolve("pedidos.json.tmp"));

        assertThrows(UncheckedIOException.class, () -> sede.pedidos.marcarEntregado(id, 30));

        assertEquals(EstadoPedido.PENDIENTE, sede.pedidos.buscar(id).estado());
        assertEquals(1, sede.pedidos.pendientes().length);
        assertEquals(0, sede.pedidos.entregados().length);
    }
}

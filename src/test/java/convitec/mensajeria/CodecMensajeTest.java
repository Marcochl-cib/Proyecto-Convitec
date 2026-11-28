package convitec.mensajeria;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import convitec.inventario.Producto;
import org.junit.jupiter.api.Test;

class CodecMensajeTest {

    private static Mensaje ida(Mensaje m) {
        return CodecMensaje.decodificar(CodecMensaje.codificar(m));
    }

    @Test
    void syncConservaElProductoCompletoConCaracteresEspeciales() {
        Producto p = new Producto("BEB-001", "Agua \"Cristal\" 600 ml", "Línea 1\nLínea 2 con ñ y \\", "Bebidas", 700);
        Mensaje leido = ida(Mensaje.sync("SJO", p, 12));
        assertEquals(TipoMensaje.SYNC, leido.tipo());
        assertEquals("SJO", leido.origen());
        assertEquals(p, leido.producto());
        assertEquals(12, leido.disponible());
    }

    @Test
    void reservarConservaLosCodigosYLasCantidadesEnOrden() {
        Mensaje m = Mensaje.reservar("LIB", "SJO", "PED-1", "corr-1",
                new String[] {"P001", "P002", "P001"}, new int[] {2, 5, 1});
        Mensaje leido = ida(m);
        assertEquals(m.id(), leido.id());
        assertEquals("SJO", leido.destino());
        assertEquals("PED-1", leido.idPedido());
        assertEquals("corr-1", leido.correlacion());
        assertArrayEquals(new String[] {"P001", "P002", "P001"}, leido.codigos());
        assertArrayEquals(new int[] {2, 5, 1}, leido.cantidades());
    }

    @Test
    void respuestaConfirmarLiberarYSolicitudSeLeenBien() {
        assertTrue(ida(Mensaje.respuestaReserva("SJO", "LIB", "PED-1", "c", true)).resultado());
        assertFalse(ida(Mensaje.respuestaReserva("SJO", "LIB", "PED-1", "c", false)).resultado());
        assertEquals(TipoMensaje.CONFIRMAR, ida(Mensaje.confirmar("LIB", "SJO", "PED-1")).tipo());
        assertEquals("PED-1", ida(Mensaje.liberar("LIB", "SJO", "PED-1")).idPedido());
        assertEquals(TipoMensaje.SYNC_SOLICITUD, ida(Mensaje.solicitudSync("LIM")).tipo());
    }

    @Test
    void rechazaTextoInvalido() {
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.decodificar(null));
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.decodificar(""));
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.decodificar("no es json"));
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.decodificar("{\"id\":\"1\""));
        assertThrows(IllegalArgumentException.class,
                () -> CodecMensaje.decodificar("{\"id\":\"1\",\"id\":\"2\",\"tipo\":\"SYNC_SOLICITUD\",\"origen\":\"LIB\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> CodecMensaje.decodificar("{\"id\":\"1\",\"tipo\":\"SYNC_SOLICITUD\",\"origen\":\"LIB\"} basura"));
    }

    @Test
    void rechazaTiposDesconocidosYCamposFaltantes() {
        assertThrows(IllegalArgumentException.class,
                () -> CodecMensaje.decodificar("{\"id\":\"1\",\"tipo\":\"VOLAR\",\"origen\":\"LIB\"}"));
        assertThrows(IllegalArgumentException.class,
                () -> CodecMensaje.decodificar("{\"id\":\"1\",\"tipo\":\"RESERVAR\",\"origen\":\"LIB\",\"destino\":\"SJO\"}"));
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.decodificar(
                "{\"id\":\"1\",\"tipo\":\"RESERVAR\",\"origen\":\"LIB\",\"destino\":\"SJO\",\"idPedido\":\"P\","
                        + "\"correlacion\":\"c\",\"codigos\":\"A,B\",\"cantidades\":\"1\"}"));
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.decodificar(
                "{\"id\":\"1\",\"tipo\":\"RESERVAR\",\"origen\":\"LIB\",\"destino\":\"SJO\",\"idPedido\":\"P\","
                        + "\"correlacion\":\"c\",\"codigos\":\"A\",\"cantidades\":\"x\"}"));
    }

    @Test
    void noCodificaCodigosConComaNiReservasVacias() {
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.codificar(
                Mensaje.reservar("LIB", "SJO", "P", "c", new String[] {"A,B"}, new int[] {1})));
        assertThrows(IllegalArgumentException.class, () -> CodecMensaje.codificar(
                Mensaje.reservar("LIB", "SJO", "P", "c", new String[0], new int[0])));
    }
}

package convitec.mensajeria;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import convitec.inventario.Inventario;
import convitec.inventario.Producto;
import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ServicioMensajeriaTest {

    private static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};
    private static final Producto AGUA = new Producto("P001", "Agua", "Agua purificada", "Bebidas", 700);
    private static final Producto GALLETAS = new Producto("P002", "Galletas", "Galletas de vainilla", "Snacks", 1200);

    private final RedMemoria red = new RedMemoria(SEDES);

    /** Una sede de prueba: inventario en memoria y su servicio de mensajería. */
    private final class Sede {
        final Inventario inventario;
        final ServicioMensajeria servicio;

        Sede(String codigo, Transporte transporte, long timeoutMs) {
            inventario = new Inventario(SEDES, codigo);
            inventario.agregarProducto(AGUA);
            inventario.agregarProducto(GALLETAS);
            servicio = new ServicioMensajeria(inventario, transporte, timeoutMs);
        }

        Sede(String codigo) {
            this(codigo, red.crear(codigo), 1000);
        }

        Sede iniciar() throws IOException {
            servicio.iniciar();
            return this;
        }
    }

    @Test
    void laDisponibilidadSeSincronizaConLasDemasSedes() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        Sede limon = new Sede("LIM").iniciar();

        sanJose.inventario.entradaExistencias("P001", 10);

        assertEquals(10, liberia.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));
        assertEquals(10, limon.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));
        assertEquals(0, liberia.inventario.disponibleLocal("P001"));

        sanJose.inventario.descontarExistencias("P001", 4);
        assertEquals(6, liberia.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));
    }

    @Test
    void unaSedeQueArrancaTardeRecibeElInventarioDeLasDemas() throws IOException {
        Sede sanJose = new Sede("SJO");
        sanJose.inventario.entradaExistencias("P001", 7);
        sanJose.inventario.entradaExistencias("P002", 3);
        sanJose.iniciar();

        Sede liberia = new Sede("LIB").iniciar(); // llega después y pide el inventario

        assertEquals(7, liberia.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));
        assertEquals(3, liberia.inventario.disponibilidadGlobal("P002").disponibleEn("SJO"));
    }

    @Test
    void unaSedeRecibeProductosQueNoConocia() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Inventario alajuela = new Inventario(SEDES, "ALA"); // catálogo vacío
        new ServicioMensajeria(alajuela, red.crear("ALA"), 1000).iniciar();

        sanJose.inventario.entradaExistencias("P002", 5);

        assertEquals("Galletas", alajuela.buscarProducto("P002").nombre());
        assertEquals(5, alajuela.disponibilidadGlobal("P002").disponibleEn("SJO"));
    }

    @Test
    void reservarEnOtraSedeApartaLasUnidadesAllaYLuegoConfirma() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);

        assertTrue(liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {4}));
        assertTrue(sanJose.inventario.tieneReserva("PED-1"));
        assertEquals(6, sanJose.inventario.disponibleLocal("P001"));
        assertEquals(6, liberia.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));

        assertTrue(liberia.servicio.confirmarEn("SJO", "PED-1"));
        assertFalse(sanJose.inventario.tieneReserva("PED-1"));
        assertEquals(6, sanJose.inventario.disponibleLocal("P001"));
        assertEquals(6, sanJose.inventario.consultarLocal()[0].existencias());
    }

    @Test
    void reservaSinDisponibilidadDevuelveFalseYNoCambiaNada() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 3);
        sanJose.inventario.entradaExistencias("P002", 1);

        assertFalse(liberia.servicio.reservarEn("SJO", "PED-1",
                new String[] {"P001", "P002"}, new int[] {2, 5})); // P002 no alcanza: todo o nada
        assertFalse(sanJose.inventario.tieneReserva("PED-1"));
        assertEquals(3, sanJose.inventario.disponibleLocal("P001"));
    }

    @Test
    void reservaConProductoInexistenteEnLaSedeProveedoraEsRechazada() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        assertFalse(liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P999"}, new int[] {1}));
        assertFalse(sanJose.inventario.tieneReserva("PED-1"));
    }

    @Test
    void liberarDevuelveLasUnidadesALaSedeProveedora() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);
        assertTrue(liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {4}));

        assertTrue(liberia.servicio.liberarEn("SJO", "PED-1"));
        assertFalse(sanJose.inventario.tieneReserva("PED-1"));
        assertEquals(10, sanJose.inventario.disponibleLocal("P001"));
        assertEquals(10, liberia.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));
    }

    @Test
    void conLaSedeLocalNoSeUsaLaRed() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        sanJose.inventario.entradaExistencias("P001", 5);

        assertTrue(sanJose.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {2}));
        assertEquals(3, sanJose.inventario.disponibleLocal("P001"));
        assertTrue(sanJose.servicio.confirmarEn("SJO", "PED-1"));
        assertFalse(sanJose.servicio.liberarEn("SJO", "PED-1")); // ya no existe
    }

    @Test
    void siLaSedeNoRespondeLaReservaFallaPorTiempoYPuedeLiberarse() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB", red.crear("LIB"), 150).iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);

        red.desconectar("SJO");
        long inicio = System.nanoTime();
        assertFalse(liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {2}));
        long milisegundos = (System.nanoTime() - inicio) / 1_000_000;
        assertTrue(milisegundos >= 100 && milisegundos < 2000, "esperó " + milisegundos + " ms");

        red.reconectar("SJO");
        assertTrue(liberia.servicio.liberarEn("SJO", "PED-1")); // seguro aunque no hubiera reserva
        assertEquals(10, sanJose.inventario.disponibleLocal("P001"));
    }

    @Test
    void unRespuestaTardiaSeIgnora() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);
        assertTrue(liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {1}));

        red.inyectar("LIB", red.ultimo(TipoMensaje.RESPUESTA_RESERVA)); // llega otra vez, nadie la espera
        assertTrue(sanJose.inventario.tieneReserva("PED-1"));
    }

    @Test
    void sinElDecoratorUnReservarTardioVuelveAApartar() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);
        liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {4});
        liberia.servicio.confirmarEn("SJO", "PED-1");

        red.inyectar("SJO", red.ultimo(TipoMensaje.RESERVAR)); // duplicado tardío
        assertTrue(sanJose.inventario.tieneReserva("PED-1")); // el problema que resuelve el decorator
    }

    @Test
    void conElDecoratorUnReservarTardioNoHaceNada(@TempDir Path carpeta) throws IOException {
        Transporte sinDuplicados = new TransporteSinDuplicados(red.crear("SJO"), carpeta.resolve("ids.txt"));
        Sede sanJose = new Sede("SJO", sinDuplicados, 1000).iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);
        assertTrue(liberia.servicio.reservarEn("SJO", "PED-1", new String[] {"P001"}, new int[] {4}));
        assertTrue(liberia.servicio.confirmarEn("SJO", "PED-1"));
        assertEquals(6, sanJose.inventario.disponibleLocal("P001"));

        red.inyectar("SJO", red.ultimo(TipoMensaje.RESERVAR)); // duplicado tardío
        assertFalse(sanJose.inventario.tieneReserva("PED-1"));
        assertEquals(6, sanJose.inventario.disponibleLocal("P001"));
    }

    @Test
    void unMensajeInvalidoNoDetieneALaSede() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();

        // disponibilidad negativa: el inventario la rechaza y la sede sigue funcionando
        Mensaje malo = Mensaje.sync("LIM", AGUA, -5);
        red.inyectar("SJO", malo);
        // sede de origen que no existe
        red.inyectar("SJO", Mensaje.sync("CAR", AGUA, 5));

        sanJose.inventario.entradaExistencias("P001", 2);
        assertEquals(2, liberia.inventario.disponibilidadGlobal("P001").disponibleEn("SJO"));
    }

    @Test
    void validaLasSedesYElTiempoDeEspera() {
        Sede sanJose = new Sede("SJO");
        assertThrows(IllegalArgumentException.class,
                () -> sanJose.servicio.reservarEn("CAR", "PED-1", new String[] {"P001"}, new int[] {1}));
        assertThrows(IllegalArgumentException.class, () -> sanJose.servicio.confirmarEn("CAR", "PED-1"));
        assertThrows(IllegalArgumentException.class, () -> sanJose.servicio.liberarEn("CAR", "PED-1"));
        assertThrows(IllegalArgumentException.class,
                () -> new ServicioMensajeria(sanJose.inventario, red.crear("LIB"), 0));
    }

    @Test
    void lasCantidadesDeLaReservaLlegaronAlaSedeSinPerderLineas() throws IOException {
        Sede sanJose = new Sede("SJO").iniciar();
        Sede liberia = new Sede("LIB").iniciar();
        sanJose.inventario.entradaExistencias("P001", 10);
        sanJose.inventario.entradaExistencias("P002", 10);

        assertTrue(liberia.servicio.reservarEn("SJO", "PED-1",
                new String[] {"P001", "P002", "P001"}, new int[] {2, 3, 1}));
        assertArrayEquals(new int[] {7, 7},
                new int[] {sanJose.inventario.disponibleLocal("P001"), sanJose.inventario.disponibleLocal("P002")});
    }
}

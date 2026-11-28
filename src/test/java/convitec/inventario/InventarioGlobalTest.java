package convitec.inventario;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class InventarioGlobalTest {

    private static final String[] SEDES = InventarioTest.SEDES; // LIB, ALA, SJO, LIM

    /** Registra los avisos del oyente como "SEDE:CODIGO=disponible". */
    private static final class Avisos implements CambioInventario {
        private final String[] registro = new String[50];
        private int cantidad;

        @Override
        public void disponibleCambio(String sede, Producto producto, int disponible) {
            registro[cantidad++] = sede + ":" + producto.codigo() + "=" + disponible;
        }

        String[] todos() {
            return java.util.Arrays.copyOf(registro, cantidad);
        }
    }

    @Test
    void consultaGlobalCombinaDisponibleLocalYCopiasRemotas() {
        Inventario sanJose = new Inventario(SEDES, "SJO");
        sanJose.agregarProducto(InventarioTest.producto("P001"));
        sanJose.entradaExistencias("P001", 10);
        sanJose.reservar("PED-1", new String[] {"P001"}, new int[] {3});
        sanJose.aplicarCambioRemoto("LIB", InventarioTest.producto("P001"), 4);
        sanJose.aplicarCambioRemoto("LIM", InventarioTest.producto("P001"), 2);

        DisponibilidadGlobal global = sanJose.disponibilidadGlobal("P001");
        assertArrayEquals(new int[] {4, 0, 7, 2}, global.porSede());
        assertEquals(7, global.disponibleEn("SJO"));
        assertEquals(0, global.disponibleEn("CAR"));
        assertEquals(13, global.total());
        assertNull(sanJose.disponibilidadGlobal("P999"));
        assertEquals(1, sanJose.consultarGlobal().length);
    }

    @Test
    void cambioRemotoAgregaProductosNuevosAlCatalogo() {
        Inventario liberia = new Inventario(SEDES, "LIB");
        liberia.aplicarCambioRemoto("ALA", InventarioTest.producto("P009"), 6);
        assertEquals("P009", liberia.buscarProducto("P009").codigo());
        assertEquals(0, liberia.disponibleLocal("P009"));
        assertEquals(6, liberia.disponibilidadGlobal("P009").disponibleEn("ALA"));
    }

    @Test
    void cambioRemotoValidaEntradasEIgnoraLaPropiaSede() {
        Inventario liberia = new Inventario(SEDES, "LIB");
        liberia.agregarProducto(InventarioTest.producto("P001"));
        liberia.entradaExistencias("P001", 5);
        liberia.aplicarCambioRemoto("LIB", InventarioTest.producto("P001"), 99);
        assertEquals(5, liberia.disponibleLocal("P001"));
        assertThrows(IllegalArgumentException.class,
                () -> liberia.aplicarCambioRemoto("CAR", InventarioTest.producto("P001"), 1));
        assertThrows(IllegalArgumentException.class,
                () -> liberia.aplicarCambioRemoto("ALA", InventarioTest.producto("P001"), -1));
    }

    @Test
    void oyenteRecibeCadaCambioDeDisponibilidad() {
        Inventario alajuela = new Inventario(SEDES, "ALA");
        Avisos avisos = new Avisos();
        alajuela.setOyente(avisos);
        alajuela.agregarProducto(InventarioTest.producto("P001"));
        alajuela.entradaExistencias("P001", 10);
        alajuela.descontarExistencias("P001", 1);
        alajuela.reservar("PED-1", new String[] {"P001"}, new int[] {4});
        alajuela.confirmarReserva("PED-1"); // no cambia el disponible: no avisa
        alajuela.reservar("PED-2", new String[] {"P001"}, new int[] {2});
        alajuela.liberarReserva("PED-2");
        alajuela.aplicarCambioRemoto("LIM", InventarioTest.producto("P001"), 8); // remoto: no avisa
        assertArrayEquals(new String[] {"ALA:P001=0", "ALA:P001=10", "ALA:P001=9", "ALA:P001=5",
                "ALA:P001=3", "ALA:P001=5"}, avisos.todos());
    }

    @Test
    void publicaTodoElInventarioLocal() {
        Inventario limon = new Inventario(SEDES, "LIM");
        limon.agregarProducto(InventarioTest.producto("P002"));
        limon.agregarProducto(InventarioTest.producto("P001"));
        Avisos avisos = new Avisos();
        limon.setOyente(avisos);
        limon.publicarInventarioLocal();
        assertArrayEquals(new String[] {"LIM:P001=0", "LIM:P002=0"}, avisos.todos());
    }

    @Test
    void dosSedesSeSincronizanPorMensajes() {
        Inventario sanJose = new Inventario(SEDES, "SJO");
        Inventario liberia = new Inventario(SEDES, "LIB");
        // Simula el intermediario: cada aviso de una sede se entrega a la otra.
        sanJose.setOyente(liberia::aplicarCambioRemoto);
        liberia.setOyente(sanJose::aplicarCambioRemoto);

        sanJose.agregarProducto(InventarioTest.producto("P001"));
        sanJose.entradaExistencias("P001", 10);
        liberia.entradaExistencias("P001", 3);
        sanJose.reservar("PED-1", new String[] {"P001"}, new int[] {4});

        assertArrayEquals(new int[] {3, 0, 6, 0}, liberia.disponibilidadGlobal("P001").porSede());
        assertArrayEquals(new int[] {3, 0, 6, 0}, sanJose.disponibilidadGlobal("P001").porSede());
    }

    @Test
    void copiasRemotasPersistenAlReiniciar(@TempDir Path carpeta) throws IOException {
        Inventario alajuela = new Inventario(SEDES, "ALA", carpeta);
        alajuela.aplicarCambioRemoto("SJO", InventarioTest.producto("P001"), 12);
        Inventario reiniciado = new Inventario(SEDES, "ALA", carpeta);
        assertEquals(12, reiniciado.disponibilidadGlobal("P001").disponibleEn("SJO"));
    }
}

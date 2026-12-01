package convitec.inventario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReservasTest {

    private Inventario inventario;

    @BeforeEach
    void crear() {
        inventario = new Inventario(InventarioTest.SEDES, "ALA");
        inventario.agregarProducto(InventarioTest.producto("P001"));
        inventario.agregarProducto(InventarioTest.producto("P002"));
        inventario.entradaExistencias("P001", 10);
        inventario.entradaExistencias("P002", 5);
    }

    @Test
    void reservarApartaUnidades() {
        assertTrue(inventario.reservar("PED-1", new String[] {"P001", "P002"}, new int[] {4, 5}));
        assertEquals(6, inventario.disponibleLocal("P001"));
        assertEquals(0, inventario.disponibleLocal("P002"));
        assertThrows(IllegalStateException.class, () -> inventario.descontarExistencias("P002", 1));
    }

    @Test
    void reservaEsTodoONada() {
        assertFalse(inventario.reservar("PED-1", new String[] {"P001", "P002"}, new int[] {4, 6}));
        assertEquals(10, inventario.disponibleLocal("P001"));
        assertEquals(5, inventario.disponibleLocal("P002"));
        assertFalse(inventario.tieneReserva("PED-1"));
    }

    @Test
    void sumaCodigosRepetidosAntesDeValidar() {
        assertFalse(inventario.reservar("PED-1", new String[] {"P002", "P002"}, new int[] {3, 3}));
        assertTrue(inventario.reservar("PED-2", new String[] {"P002", "P002"}, new int[] {2, 3}));
        assertEquals(0, inventario.disponibleLocal("P002"));
    }

    @Test
    void confirmarDescuentaExistencias() {
        inventario.reservar("PED-1", new String[] {"P001"}, new int[] {4});
        assertTrue(inventario.confirmarReserva("PED-1"));
        assertEquals(6, inventario.disponibleLocal("P001"));
        assertEquals(6, inventario.consultarLocal()[0].existencias());
        assertEquals(0, inventario.consultarLocal()[0].reservado());
        assertFalse(inventario.confirmarReserva("PED-1"));
    }

    @Test
    void liberarDevuelveUnidades() {
        inventario.reservar("PED-1", new String[] {"P001"}, new int[] {4});
        assertTrue(inventario.liberarReserva("PED-1"));
        assertEquals(10, inventario.disponibleLocal("P001"));
        assertFalse(inventario.liberarReserva("PED-1"));
        assertFalse(inventario.liberarReserva("NO-EXISTE"));
    }

    @Test
    void reservaDuplicadaEsIdempotente() {
        assertTrue(inventario.reservar("PED-1", new String[] {"P001"}, new int[] {4}));
        assertTrue(inventario.reservar("PED-1", new String[] {"P001"}, new int[] {4}));
        assertEquals(6, inventario.disponibleLocal("P001"));
        assertThrows(IllegalStateException.class,
                () -> inventario.reservar("PED-1", new String[] {"P001"}, new int[] {5}));
    }

    @Test
    void rechazaLineasInvalidas() {
        assertThrows(IllegalArgumentException.class,
                () -> inventario.reservar("PED-1", new String[0], new int[0]));
        assertThrows(IllegalArgumentException.class,
                () -> inventario.reservar("PED-1", new String[] {"P001"}, new int[] {1, 2}));
        assertThrows(IllegalArgumentException.class,
                () -> inventario.reservar("PED-1", new String[] {"P999"}, new int[] {1}));
        assertThrows(IllegalArgumentException.class,
                () -> inventario.reservar(" ", new String[] {"P001"}, new int[] {1}));
        assertThrows(IllegalArgumentException.class,
                () -> inventario.reservar("PED-1", new String[] {"P001"}, new int[] {0}));
        assertEquals(10, inventario.disponibleLocal("P001"));
    }
}

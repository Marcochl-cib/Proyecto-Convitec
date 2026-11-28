package convitec.inventario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class InventarioTest {

    static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};

    static Producto producto(String codigo) {
        return new Producto(codigo, "Producto " + codigo, "Descripción", "Bebidas", 1000);
    }

    private Inventario inventario;

    @BeforeEach
    void crear() {
        inventario = new Inventario(SEDES, "SJO");
        inventario.agregarProducto(producto("P002"));
        inventario.agregarProducto(producto("P001"));
    }

    @Test
    void validaSedes() {
        assertThrows(IllegalArgumentException.class, () -> new Inventario(new String[0], "SJO"));
        assertThrows(IllegalArgumentException.class, () -> new Inventario(new String[] {"A", "A"}, "A"));
        assertThrows(IllegalArgumentException.class, () -> new Inventario(SEDES, "CAR"));
        assertEquals("SJO", inventario.sedeLocal());
    }

    @Test
    void validaProducto() {
        assertThrows(IllegalArgumentException.class, () -> new Producto(" ", "n", "d", "c", 1));
        assertThrows(IllegalArgumentException.class, () -> new Producto("P", "n", "d", "c", 0));
        assertEquals("", new Producto("P", "n", null, "c", 1).descripcion());
    }

    @Test
    void rechazaProductoDuplicado() {
        assertThrows(IllegalArgumentException.class, () -> inventario.agregarProducto(producto("P001")));
        assertEquals(2, inventario.cantidadProductos());
    }

    @Test
    void buscaProductos() {
        assertEquals("P001", inventario.buscarProducto("P001").codigo());
        assertNull(inventario.buscarProducto("P999"));
    }

    @Test
    void entradaYDescuentoDeExistencias() {
        inventario.entradaExistencias("P001", 10);
        inventario.descontarExistencias("P001", 4);
        assertEquals(6, inventario.disponibleLocal("P001"));
    }

    @Test
    void rechazaDescuentoMayorQueExistencias() {
        inventario.entradaExistencias("P001", 3);
        assertThrows(IllegalStateException.class, () -> inventario.descontarExistencias("P001", 4));
        assertEquals(3, inventario.disponibleLocal("P001"));
    }

    @Test
    void rechazaCantidadesInvalidasYProductosInexistentes() {
        assertThrows(IllegalArgumentException.class, () -> inventario.entradaExistencias("P001", 0));
        assertThrows(IllegalArgumentException.class, () -> inventario.descontarExistencias("P001", -1));
        assertThrows(IllegalArgumentException.class, () -> inventario.entradaExistencias("P999", 1));
        assertThrows(IllegalArgumentException.class, () -> inventario.disponibleLocal(null));
    }

    @Test
    void rechazaDesbordamiento() {
        inventario.entradaExistencias("P001", Integer.MAX_VALUE);
        assertThrows(IllegalArgumentException.class, () -> inventario.entradaExistencias("P001", 1));
        assertEquals(Integer.MAX_VALUE, inventario.disponibleLocal("P001"));
    }

    @Test
    void consultaLocalOrdenadaPorCodigo() {
        inventario.entradaExistencias("P002", 5);
        ExistenciaLocal[] local = inventario.consultarLocal();
        assertEquals("P001", local[0].producto().codigo());
        assertEquals("P002", local[1].producto().codigo());
        assertEquals(5, local[1].existencias());
        assertEquals(0, new Inventario(SEDES, "LIB").consultarLocal().length);
    }
}

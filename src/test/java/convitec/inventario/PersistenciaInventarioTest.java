package convitec.inventario;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PersistenciaInventarioTest {

    private static final String[] SEDES = InventarioTest.SEDES;

    @TempDir
    Path carpeta;

    private Inventario abrir() throws IOException {
        return new Inventario(SEDES, "LIM", carpeta);
    }

    @Test
    void carpetaVaciaIniciaSinDatos() throws IOException {
        assertEquals(0, abrir().cantidadProductos());
    }

    @Test
    void reconstruyeCatalogoExistenciasYReservasAlReiniciar() throws IOException {
        Inventario inventario = abrir();
        inventario.agregarProducto(new Producto("P002", "Café \"premium\"", "Línea 1\nLínea 2\t\\ ñ", "Bebidas", 4200));
        inventario.agregarProducto(InventarioTest.producto("P001"));
        inventario.entradaExistencias("P001", 10);
        inventario.entradaExistencias("P002", 3);
        inventario.descontarExistencias("P001", 2);
        inventario.reservar("PED-1", new String[] {"P001", "P002"}, new int[] {5, 1});
        inventario.reservar("PED-2", new String[] {"P002"}, new int[] {2});

        Inventario reiniciado = abrir();
        ExistenciaLocal[] local = reiniciado.consultarLocal();
        assertEquals(2, local.length);
        assertEquals(new ExistenciaLocal(InventarioTest.producto("P001"), 8, 5, 3), local[0]);
        assertEquals("Línea 1\nLínea 2\t\\ ñ", local[1].producto().descripcion());
        assertEquals("Café \"premium\"", local[1].producto().nombre());
        assertEquals(0, local[1].disponible());
        assertTrue(reiniciado.tieneReserva("PED-1"));

        assertTrue(reiniciado.confirmarReserva("PED-1"));
        assertTrue(reiniciado.liberarReserva("PED-2"));
        Inventario otraVez = abrir();
        assertFalse(otraVez.tieneReserva("PED-1"));
        assertEquals(3, otraVez.disponibleLocal("P001"));
        assertEquals(2, otraVez.disponibleLocal("P002"));
    }

    @Test
    void importaSemillaUnaSolaVez() throws IOException {
        Path semilla = Path.of("datos", "productos-semilla.json");
        Inventario inventario = abrir();
        int agregados = inventario.importarProductos(semilla);
        assertTrue(agregados >= 10);
        assertEquals(0, inventario.importarProductos(semilla));
        assertEquals(agregados, abrir().cantidadProductos());
    }

    @Test
    void rechazaJsonCorrupto() throws IOException {
        Files.writeString(carpeta.resolve("productos.json"), "[{\"codigo\": \"P001\",");
        IllegalStateException error = assertThrows(IllegalStateException.class, this::abrir);
        assertTrue(error.getMessage().contains("productos.json"));
    }

    @Test
    void rechazaExistenciasDeProductoInexistente() throws IOException {
        Files.writeString(carpeta.resolve("inventario.json"),
                "[{\"tipo\": \"existencia\", \"codigo\": \"P404\", \"sede\": \"LIM\", \"cantidad\": 1}]");
        assertThrows(IllegalStateException.class, this::abrir);
    }

    @Test
    void rechazaReservaMayorQueExistencias() throws IOException {
        Inventario inventario = abrir();
        inventario.agregarProducto(InventarioTest.producto("P001"));
        Files.writeString(carpeta.resolve("inventario.json"),
                "[{\"tipo\": \"reserva\", \"pedido\": \"PED-1\", \"codigo\": \"P001\", \"cantidad\": 1}]");
        assertThrows(IllegalStateException.class, this::abrir);
    }

    @Test
    void revierteElCambioSiNoSePuedeGuardar() throws IOException {
        Inventario inventario = abrir();
        inventario.agregarProducto(InventarioTest.producto("P001"));
        inventario.entradaExistencias("P001", 5);
        Files.createDirectory(carpeta.resolve("inventario.json.tmp")); // fuerza el fallo de escritura
        assertThrows(UncheckedIOException.class, () -> inventario.entradaExistencias("P001", 1));
        assertThrows(UncheckedIOException.class,
                () -> inventario.reservar("PED-1", new String[] {"P001"}, new int[] {2}));
        assertEquals(5, inventario.disponibleLocal("P001"));
        assertFalse(inventario.tieneReserva("PED-1"));
    }

    @Test
    void jsonRechazaFormatosInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> Json.leerArreglo("{}"));
        assertThrows(IllegalArgumentException.class, () -> Json.leerArreglo("[{\"a\": 1, \"a\": 2}]"));
        assertThrows(IllegalArgumentException.class, () -> Json.leerArreglo("[{\"a\": tru}]"));
        assertThrows(IllegalArgumentException.class, () -> Json.leerArreglo("[] extra"));
        assertThrows(IllegalArgumentException.class, () -> Json.leerArreglo("[{\"a\": \"sin cerrar}]"));
        assertEquals(0, Json.leerArreglo(" [ ] ").length);
        assertEquals("é", Json.leerArreglo("[{\"a\": \"\\u00e9\"}]")[0].texto("a"));
    }
}

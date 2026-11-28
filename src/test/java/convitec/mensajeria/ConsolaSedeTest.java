package convitec.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import convitec.inventario.Inventario;
import convitec.inventario.Producto;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ConsolaSedeTest {

    private static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};
    private static final Producto AGUA = new Producto("P001", "Agua", "Agua purificada", "Bebidas", 700);

    private final RedMemoria red = new RedMemoria(SEDES);

    private Inventario nuevaSede(String codigo) throws IOException {
        Inventario inventario = new Inventario(SEDES, codigo);
        inventario.agregarProducto(AGUA);
        new ServicioMensajeria(inventario, red.crear(codigo), 500).iniciar();
        return inventario;
    }

    /** Ejecuta los comandos en la consola de una sede y devuelve lo que imprimió. */
    private String correr(Inventario inventario, String comandos) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        PrintStream salida = new PrintStream(bytes, true, StandardCharsets.UTF_8);
        // el servicio de esa sede se obtiene de nuevo: la consola solo necesita el mismo inventario
        ServicioMensajeria servicio = new ServicioMensajeria(inventario, red.crear(inventario.sedeLocal()), 500);
        servicio.iniciar();
        new ConsolaSede(inventario, servicio, new BufferedReader(new StringReader(comandos)), salida).ejecutar();
        return bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void reservaConfirmaYLiberaEntreSedesDesdeLaConsola() throws IOException {
        Inventario sanJose = nuevaSede("SJO");
        Inventario liberia = nuevaSede("LIB");
        correr(sanJose, "entrada P001 10\nsalir\n");

        String texto = correr(liberia, "reservar SJO PED-1 P001:4\nsalir\n");
        assertTrue(texto.contains("Reservado en SJO"), texto);
        assertTrue(sanJose.tieneReserva("PED-1"));

        correr(liberia, "liberar SJO PED-1\nsalir\n");
        assertFalse(sanJose.tieneReserva("PED-1"));
        assertEquals(10, sanJose.disponibleLocal("P001"));
    }

    @Test
    void muestraElCatalogoGlobalConLaDisponibilidadDeCadaSede() throws IOException {
        Inventario sanJose = nuevaSede("SJO");
        Inventario liberia = nuevaSede("LIB");
        correr(sanJose, "entrada P001 7\nsalir\n");

        String texto = correr(liberia, "global\nsalir\n");
        assertTrue(texto.contains("P001  Agua  | LIB=0 ALA=0 SJO=7 LIM=0"), texto);
    }

    @Test
    void lasEntradasInvalidasSeReportanYLaConsolaSigue() throws IOException {
        Inventario sanJose = nuevaSede("SJO");
        String texto = correr(sanJose, "volar\nentrada\nentrada P001 abc\nentrada P999 1\n"
                + "reservar SJO PED-1 mal\nreservar CAR PED-1 P001:1\nlocal\nsalir\n");
        assertTrue(texto.contains("Comando desconocido: volar"), texto);
        assertTrue(texto.contains("Uso: entrada"), texto);
        assertTrue(texto.contains("No es un número: abc"), texto);
        assertTrue(texto.contains("Formato inválido"), texto);
        assertTrue(texto.contains("Sede desconocida: CAR"), texto);
        assertTrue(texto.contains("P001  Agua  existencias=0 reservado=0 disponible=0"), texto);
    }

    @Test
    void terminaConSalirOAlAcabarseLaEntrada() throws IOException {
        Inventario sanJose = nuevaSede("SJO");
        assertTrue(correr(sanJose, "").contains("Sede SJO lista"));
        assertFalse(correr(sanJose, "salir\nglobal\n").contains("P001"));
    }
}

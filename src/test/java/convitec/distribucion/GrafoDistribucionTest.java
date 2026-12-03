package convitec.distribucion;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import convitec.distribucion.GrafoDistribucion.Camino;
import convitec.distribucion.GrafoDistribucion.Recorrido;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Pruebas del grafo de distribución con la red real de datos/rutas.json. */
class GrafoDistribucionTest {

    private GrafoDistribucion grafo;

    @BeforeEach
    void cargarRed() throws IOException {
        grafo = GrafoDistribucion.cargar(Path.of("datos", "rutas.json"));
    }

    private static GrafoDistribucion desdeTexto(Path carpeta, String json) throws IOException {
        Path archivo = carpeta.resolve("rutas.json");
        Files.writeString(archivo, json);
        return GrafoDistribucion.cargar(archivo);
    }

    // ---------- carga ----------

    @Test
    void cargaLas13UbicacionesEnElOrdenDelJson() {
        assertArrayEquals(new String[] {"LIB", "Cañas", "Puntarenas", "Orotina", "ALA", "SJO",
                "Heredia", "Cartago", "Paraíso", "Turrialba", "Guápiles", "Siquirres", "LIM"},
                grafo.ubicaciones());
    }

    @Test
    void ubicacionesDevuelveUnaCopia() {
        String[] copia = grafo.ubicaciones();
        copia[0] = "otra";
        assertEquals("LIB", grafo.ubicaciones()[0]);
    }

    @Test
    void arregloVacioDaUnGrafoSinUbicaciones(@TempDir Path carpeta) throws IOException {
        assertEquals(0, desdeTexto(carpeta, "[]").ubicaciones().length);
    }

    @Test
    void rechazaJsonQueNoEsArreglo(@TempDir Path carpeta) {
        assertThrows(IllegalArgumentException.class, () -> desdeTexto(carpeta, "{}"));
    }

    @Test
    void rechazaTiempoCeroONegativo(@TempDir Path carpeta) {
        assertThrows(IllegalArgumentException.class,
                () -> desdeTexto(carpeta, "[{\"origen\":\"A\",\"destino\":\"B\",\"tiempo\":0}]"));
        assertThrows(IllegalArgumentException.class,
                () -> desdeTexto(carpeta, "[{\"origen\":\"A\",\"destino\":\"B\",\"tiempo\":-5}]"));
    }

    @Test
    void rechazaRutaSinCampoObligatorio(@TempDir Path carpeta) {
        assertThrows(IllegalArgumentException.class,
                () -> desdeTexto(carpeta, "[{\"origen\":\"A\",\"destino\":\"B\"}]"));
    }

    @Test
    void rechazaTiemposContradictoriosParaLaMismaRuta(@TempDir Path carpeta) {
        String json = "[{\"origen\":\"A\",\"destino\":\"B\",\"tiempo\":10},"
                + "{\"origen\":\"B\",\"destino\":\"A\",\"tiempo\":20}]";
        assertThrows(IllegalArgumentException.class, () -> desdeTexto(carpeta, json));
    }

    // ---------- camino mínimo ----------

    @Test
    void sjoACartagoSon45Minutos() {
        Camino camino = grafo.caminoMinimo("SJO", "Cartago");
        assertEquals(45, camino.minutos());
        assertArrayEquals(new String[] {"SJO", "Cartago"}, camino.ubicaciones());
    }

    @Test
    void eligeElCaminoMasCortoYNoElDirecto() {
        // Puntarenas-ALA directo son 80, por Orotina serían 100.
        assertEquals(80, grafo.caminoMinimo("Puntarenas", "ALA").minutos());
        // ALA-SJO directo son 35, por Heredia serían 40.
        assertEquals(35, grafo.caminoMinimo("ALA", "SJO").minutos());
    }

    @Test
    void sjoALimUsaLaRutaPorTurrialba() {
        Camino camino = grafo.caminoMinimo("SJO", "LIM");
        assertEquals(180, camino.minutos());
        assertArrayEquals(new String[] {"SJO", "Cartago", "Paraíso", "Turrialba", "LIM"},
                camino.ubicaciones());
    }

    @Test
    void alaALimPasaPorSjo() {
        Camino camino = grafo.caminoMinimo("ALA", "LIM");
        assertEquals(215, camino.minutos());
        assertEquals("ALA", camino.ubicaciones()[0]);
        assertEquals("SJO", camino.ubicaciones()[1]);
        assertEquals("LIM", camino.ubicaciones()[camino.ubicaciones().length - 1]);
    }

    @Test
    void elGrafoEsNoDirigido() {
        assertEquals(grafo.caminoMinimo("SJO", "LIM").minutos(),
                grafo.caminoMinimo("LIM", "SJO").minutos());
        assertEquals(45, grafo.caminoMinimo("Cartago", "SJO").minutos());
    }

    @Test
    void caminoAUnoMismoCuestaCero() {
        Camino camino = grafo.caminoMinimo("SJO", "SJO");
        assertEquals(0, camino.minutos());
        assertArrayEquals(new String[] {"SJO"}, camino.ubicaciones());
    }

    // ---------- alcanzabilidad ----------

    @Test
    void libSoloSeConectaConCanas() {
        assertTrue(grafo.esAlcanzable("LIB", "Cañas"));
        assertEquals(65, grafo.caminoMinimo("LIB", "Cañas").minutos());
    }

    @Test
    void libNoLlegaAlRestoDeLaRed() {
        assertFalse(grafo.esAlcanzable("LIB", "Cartago"));
        assertFalse(grafo.esAlcanzable("SJO", "LIB"));
        assertNull(grafo.caminoMinimo("LIB", "SJO"));
    }

    @Test
    void sedesDelComponentePrincipalSeAlcanzanEntreSi() {
        assertTrue(grafo.esAlcanzable("SJO", "ALA"));
        assertTrue(grafo.esAlcanzable("ALA", "LIM"));
        assertTrue(grafo.esAlcanzable("LIM", "SJO"));
    }

    @Test
    void ubicacionDesconocidaLanzaExcepcion() {
        assertThrows(IllegalArgumentException.class, () -> grafo.caminoMinimo("SJO", "Marte"));
        assertThrows(IllegalArgumentException.class, () -> grafo.esAlcanzable("Marte", "SJO"));
    }

    // ---------- planificación ----------

    @Test
    void sinPendientesElRecorridoEsVacio() {
        Recorrido recorrido = grafo.planificar("SJO", new String[0]);
        assertEquals(0, recorrido.tramos().length);
        assertEquals(0, recorrido.destinosInalcanzables().length);
        assertEquals(0, recorrido.minutosTotales());
    }

    @Test
    void unSoloDestinoDaUnSoloTramo() {
        Recorrido recorrido = grafo.planificar("SJO", new String[] {"Cartago"});
        assertEquals(1, recorrido.tramos().length);
        assertEquals(45, recorrido.minutosTotales());
    }

    @Test
    void visitaPrimeroElMasCercanoYRecalculaDesdeLaNuevaPosicion() {
        Recorrido recorrido = grafo.planificar("SJO", new String[] {"Guápiles", "Turrialba", "Cartago"});
        assertEquals(3, recorrido.tramos().length);
        // Desde SJO: Cartago 45, Guápiles 70, Turrialba 105.
        assertEquals("Cartago", ultimo(recorrido.tramos()[0]));
        assertEquals(45, recorrido.tramos()[0].minutos());
        // Desde Cartago: Turrialba 60 gana a Guápiles 115.
        assertEquals("Turrialba", ultimo(recorrido.tramos()[1]));
        assertEquals(60, recorrido.tramos()[1].minutos());
        // Desde Turrialba: Guápiles 80.
        assertEquals("Guápiles", ultimo(recorrido.tramos()[2]));
        assertEquals(80, recorrido.tramos()[2].minutos());
        assertEquals(185, recorrido.minutosTotales());
        assertEquals(0, recorrido.destinosInalcanzables().length);
    }

    @Test
    void cadaTramoArrancaDondeTerminoElAnterior() {
        Recorrido recorrido = grafo.planificar("ALA", new String[] {"LIM", "Heredia", "Cartago"});
        assertEquals("ALA", recorrido.tramos()[0].ubicaciones()[0]);
        for (int i = 1; i < recorrido.tramos().length; i++) {
            assertEquals(ultimo(recorrido.tramos()[i - 1]), recorrido.tramos()[i].ubicaciones()[0]);
        }
    }

    @Test
    void destinosRepetidosSeAgrupanEnUnSoloTramo() {
        Recorrido recorrido = grafo.planificar("SJO", new String[] {"Cartago", "Cartago", "Cartago"});
        assertEquals(1, recorrido.tramos().length);
        assertEquals(45, recorrido.minutosTotales());
    }

    @Test
    void destinoIgualAlOrigenCuestaCeroMinutos() {
        Recorrido recorrido = grafo.planificar("SJO", new String[] {"SJO"});
        assertEquals(1, recorrido.tramos().length);
        assertEquals(0, recorrido.minutosTotales());
    }

    @Test
    void destinosInalcanzablesSeReportanSinRomperElRecorrido() {
        Recorrido recorrido = grafo.planificar("SJO", new String[] {"Cartago", "LIB"});
        assertEquals(1, recorrido.tramos().length);
        assertEquals(45, recorrido.minutosTotales());
        assertArrayEquals(new String[] {"LIB"}, recorrido.destinosInalcanzables());
    }

    @Test
    void desdeLibSoloSeAtiendeCanas() {
        Recorrido recorrido = grafo.planificar("LIB", new String[] {"Cañas", "SJO", "LIM"});
        assertEquals(1, recorrido.tramos().length);
        assertEquals(65, recorrido.minutosTotales());
        assertArrayEquals(new String[] {"SJO", "LIM"}, recorrido.destinosInalcanzables());
    }

    @Test
    void sedeODestinoDesconocidosLanzanExcepcion() {
        assertThrows(IllegalArgumentException.class,
                () -> grafo.planificar("Marte", new String[] {"SJO"}));
        assertThrows(IllegalArgumentException.class,
                () -> grafo.planificar("SJO", new String[] {"Marte"}));
    }

    private static String ultimo(Camino camino) {
        return camino.ubicaciones()[camino.ubicaciones().length - 1];
    }
}

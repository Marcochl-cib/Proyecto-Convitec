package convitec.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import convitec.distribucion.GrafoDistribucion;
import convitec.inventario.Inventario;
import convitec.inventario.Json;
import convitec.inventario.Producto;
import convitec.mensajeria.RedMemoria;
import convitec.mensajeria.ServicioMensajeria;
import convitec.pedidos.GestorPedidos;
import convitec.pedidos.ValidadorRutaGrafo;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Rutas web de ventas: historial, resumen con producto estrella y peores pedidos. */
class WebVentasTest {

    private static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};

    private final HttpClient cliente = HttpClient.newHttpClient();
    private GestorPedidos pedidos;
    private HttpServer servidor;

    @BeforeEach
    void iniciar() throws Exception {
        Inventario inventario = new Inventario(SEDES, "SJO");
        inventario.agregarProducto(new Producto("BEB-001", "Agua", "Sin gas", "Bebidas", 700));
        inventario.agregarProducto(new Producto("CAF-001", "Café", "Molido", "Bebidas", 4200));
        inventario.entradaExistencias("BEB-001", 100);
        inventario.entradaExistencias("CAF-001", 100);
        ServicioMensajeria mensajeria = new ServicioMensajeria(inventario, new RedMemoria(SEDES).crear("SJO"), 1000);
        mensajeria.iniciar();
        GrafoDistribucion grafo = GrafoDistribucion.cargar(Path.of("datos", "rutas.json"));
        pedidos = new GestorPedidos(inventario, mensajeria, new ValidadorRutaGrafo(grafo));
        servidor = ServidorWeb.iniciar(0, "SJO", inventario, pedidos, grafo);
    }

    @AfterEach
    void detener() {
        servidor.stop(0);
    }

    private HttpResponse<String> get(String ruta) throws Exception {
        URI url = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + ruta);
        return cliente.send(HttpRequest.newBuilder(url).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> metodo(String metodo, String ruta) throws Exception {
        URI url = URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + ruta);
        return cliente.send(HttpRequest.newBuilder(url).method(metodo, HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    /** Pedido de un producto hacia Cartago, entregado en esos minutos. */
    private String vender(String codigo, int cantidad, long minutos) {
        String id = pedidos.registrarPedido("Cartago", new String[] {codigo}, new int[] {cantidad}).pedido().id();
        pedidos.marcarEntregado(id, minutos);
        return id;
    }

    @Test
    void sinVentasTodoVieneVacio() throws Exception {
        assertEquals(0, Json.leerArreglo(get("/api/ventas").body()).length);
        assertEquals(0, Json.leerArreglo(get("/api/ventas/peores").body()).length);

        Json.Objeto resumen = Json.leerArreglo(get("/api/ventas/resumen").body())[0];
        assertEquals(0, resumen.entero("pedidos"));
        assertEquals(0, resumen.entero("ingresos"));
        assertEquals("", resumen.texto("estrellaCodigo"));
        assertEquals(0, resumen.entero("estrellaIngresos"));
    }

    @Test
    void elHistorialSoloTraeLosEntregados() throws Exception {
        String entregado = vender("BEB-001", 3, 25);
        pedidos.registrarPedido("Cartago", new String[] {"CAF-001"}, new int[] {1}); // queda pendiente

        HttpResponse<String> r = get("/api/ventas");

        assertEquals(200, r.statusCode());
        assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        Json.Objeto[] filas = Json.leerArreglo(r.body());
        assertEquals(1, filas.length);
        assertEquals(entregado, filas[0].texto("id"));
        assertEquals("Cartago", filas[0].texto("destino"));
        assertEquals("Agua ×3", filas[0].texto("productos"));
        assertEquals(3, filas[0].entero("unidades"));
        assertEquals(2100, filas[0].entero("monto"));
        assertEquals(25, filas[0].entero("minutos"));
        assertEquals(84, filas[0].entero("rendimiento")); // 2 100 / 25
        assertTrue(filas[0].texto("fechaEntrega").length() > 0);
    }

    @Test
    void elResumenIncluyeElProductoEstrellaPorIngresos() throws Exception {
        vender("BEB-001", 10, 20); // 7 000 con 10 unidades
        vender("CAF-001", 2, 60);  // 8 400 con 2 unidades

        Json.Objeto resumen = Json.leerArreglo(get("/api/ventas/resumen").body())[0];

        assertEquals(2, resumen.entero("pedidos"));
        assertEquals(12, resumen.entero("unidades"));
        assertEquals(15400, resumen.entero("ingresos"));
        assertEquals("CAF-001", resumen.texto("estrellaCodigo"));
        assertEquals("Café", resumen.texto("estrellaNombre"));
        assertEquals(2, resumen.entero("estrellaUnidades"));
        assertEquals(8400, resumen.entero("estrellaIngresos"));
    }

    @Test
    void losPeoresVanDelMenorRendimientoAlMayorYSeLimitanConN() throws Exception {
        vender("BEB-001", 10, 10);           // 700/min
        String lento = vender("CAF-001", 2, 60); // 140/min
        String medio = vender("BEB-001", 5, 20); // 175/min

        Json.Objeto[] peores = Json.leerArreglo(get("/api/ventas/peores?n=2").body());

        assertEquals(2, peores.length);
        assertEquals(lento, peores[0].texto("id"));
        assertEquals(140, peores[0].entero("rendimiento"));
        assertEquals(medio, peores[1].texto("id"));
        assertEquals(3, Json.leerArreglo(get("/api/ventas/peores").body()).length); // por defecto hasta 5
    }

    @Test
    void unTrasladoDeCeroMinutosSaleConRendimientoCero() throws Exception {
        vender("CAF-001", 1, 0);

        Json.Objeto fila = Json.leerArreglo(get("/api/ventas/peores").body())[0];

        assertEquals(0, fila.entero("minutos"));
        assertEquals(0, fila.entero("rendimiento"));
    }

    @Test
    void unaCantidadInvalidaDevuelve400() throws Exception {
        for (String n : new String[] {"0", "-1", "abc", "51"}) {
            HttpResponse<String> r = get("/api/ventas/peores?n=" + n);
            assertEquals(400, r.statusCode(), n);
            assertTrue(Json.leerArreglo(r.body())[0].texto("error").contains("entero entre 1 y 50"), n);
        }
    }

    @Test
    void soloAceptaGetYRutasExactas() throws Exception {
        assertEquals(405, metodo("POST", "/api/ventas").statusCode());
        assertEquals(405, metodo("DELETE", "/api/ventas/resumen").statusCode());
        assertEquals(404, get("/api/ventas/otra").statusCode());
    }

    @Test
    void laPantallaDeVentasSeSirve() throws Exception {
        HttpResponse<String> r = get("/ventas.html");

        assertEquals(200, r.statusCode());
        assertTrue(r.body().contains("Producto estrella"));
        assertTrue(get("/comun.js").body().contains("/ventas.html"));
    }
}

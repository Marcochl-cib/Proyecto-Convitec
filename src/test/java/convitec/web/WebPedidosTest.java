package convitec.web;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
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

/** Rutas web de pedidos con dos sedes reales en memoria (SJO y ALA) y el grafo de datos/rutas.json. */
class WebPedidosTest {

    private static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};

    private final HttpClient cliente = HttpClient.newHttpClient();
    private final RedMemoria red = new RedMemoria(SEDES);
    private Inventario sanJose;
    private Inventario alajuela;
    private GestorPedidos pedidos;
    private GrafoDistribucion grafo;
    private HttpServer servidor;

    private record Sede(Inventario inventario, ServicioMensajeria mensajeria) {
    }

    private Sede sede(String codigo) throws Exception {
        Inventario inventario = new Inventario(SEDES, codigo);
        inventario.agregarProducto(new Producto("BEB-001", "Agua", "Sin gas", "Bebidas", 700));
        inventario.agregarProducto(new Producto("SNK-001", "Galletas", "Vainilla", "Snacks", 1200));
        ServicioMensajeria mensajeria = new ServicioMensajeria(inventario, red.crear(codigo), 1000);
        mensajeria.iniciar();
        return new Sede(inventario, mensajeria);
    }

    @BeforeEach
    void iniciar() throws Exception {
        Sede sjo = sede("SJO");
        sanJose = sjo.inventario();
        alajuela = sede("ALA").inventario();
        sanJose.entradaExistencias("BEB-001", 10);
        alajuela.entradaExistencias("SNK-001", 4);
        grafo = GrafoDistribucion.cargar(Path.of("datos", "rutas.json"));
        pedidos = new GestorPedidos(sanJose, sjo.mensajeria(), new ValidadorRutaGrafo(grafo));
        servidor = ServidorWeb.iniciar(0, "SJO", sanJose, pedidos, grafo);
    }

    @AfterEach
    void detener() {
        servidor.stop(0);
    }

    private HttpResponse<String> get(String ruta) throws Exception {
        return cliente.send(HttpRequest.newBuilder(url(ruta)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String ruta, String formulario) throws Exception {
        return cliente.send(HttpRequest.newBuilder(url(ruta))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formulario)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> metodo(String metodo, String ruta) throws Exception {
        return cliente.send(HttpRequest.newBuilder(url(ruta)).method(metodo, HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI url(String ruta) {
        return URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + ruta);
    }

    private static Json.Objeto[] filas(HttpResponse<String> respuesta) {
        return Json.leerArreglo(respuesta.body());
    }

    // ---- registrar ----

    @Test
    void registraUnPedidoConProductosDeVariasSedes() throws Exception {
        HttpResponse<String> r = post("/api/pedidos",
                "destino=Cartago&codigo=BEB-001&cantidad=3&codigo=SNK-001&cantidad=2");

        assertEquals(200, r.statusCode());
        assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("application/json"));
        Json.Objeto resultado = filas(r)[0];
        assertEquals(1, resultado.entero("aceptado"), resultado.texto("mensaje"));
        assertEquals("SJO-000001", resultado.texto("id"));
        assertEquals("PENDIENTE", resultado.texto("estado"));
        assertEquals(3 * 700 + 2 * 1200, resultado.entero("monto"));
        assertEquals("SJO,ALA", resultado.texto("sedes"));
        assertTrue(resultado.texto("mensaje").contains("aceptado"), resultado.texto("mensaje"));
        assertEquals(7, sanJose.disponibleLocal("BEB-001"));
        assertEquals(2, alajuela.disponibleLocal("SNK-001"));
    }

    @Test
    void unDestinoSinRutaDevuelveElRechazoConSuMotivo() throws Exception {
        HttpResponse<String> r = post("/api/pedidos", "destino=LIB&codigo=BEB-001&cantidad=2");

        assertEquals(200, r.statusCode());
        Json.Objeto resultado = filas(r)[0];
        assertEquals(0, resultado.entero("aceptado"));
        assertEquals("RECHAZADO", resultado.texto("estado"));
        assertTrue(resultado.texto("mensaje").contains("no existe una ruta de entrega desde la sede SJO hasta LIB"),
                resultado.texto("mensaje"));
        assertEquals(10, sanJose.disponibleLocal("BEB-001"));
    }

    @Test
    void elDestinoYLosCodigosSeDecodificanDelFormulario() throws Exception {
        HttpResponse<String> r = post("/api/pedidos", "destino=Para%C3%ADso&codigo=BEB-001&cantidad=+1+");

        Json.Objeto resultado = filas(r)[0];
        assertEquals(1, resultado.entero("aceptado"), resultado.texto("mensaje"));
        assertEquals("Paraíso", pedidos.buscar(resultado.texto("id")).destino());
    }

    @Test
    void losFormulariosInvalidosDevuelven400ConElError() throws Exception {
        String[][] casos = {
            {"codigo=BEB-001&cantidad=1", "punto de entrega"},
            {"destino=Cartago", "al menos un producto"},
            {"destino=Cartago&codigo=BEB-001", "su cantidad"},
            {"destino=Cartago&codigo=BEB-001&cantidad=dos", "número entero"},
            {"destino=Cartago&codigo=BEB-001&cantidad=0", "positiva"},
            {"destino=Cartago&codigo=&cantidad=1", "fila 1"},
            {"destino=Cartago&codigo=XXX-999&cantidad=1", "Producto inexistente"},
            {"destino=Cartago&codigo=BEB-001&cantidad=" + "9".repeat(WebPedidos.MAXIMO_CUERPO), "demasiado grande"},
        };
        for (String[] caso : casos) {
            HttpResponse<String> r = post("/api/pedidos", caso[0]);
            assertEquals(400, r.statusCode(), caso[0]);
            String error = filas(r)[0].texto("error");
            assertTrue(error.contains(caso[1]), caso[1] + " ≠ " + error);
        }
        assertEquals(0, pedidos.historial().length);
        assertEquals(10, sanJose.disponibleLocal("BEB-001"));
    }

    // ---- consultar ----

    @Test
    void elHistorialSePuedeFiltrarPorEstado() throws Exception {
        post("/api/pedidos", "destino=Cartago&codigo=BEB-001&cantidad=2");
        post("/api/pedidos", "destino=LIB&codigo=BEB-001&cantidad=1");
        post("/api/pedidos", "destino=Heredia&codigo=BEB-001&cantidad=1&codigo=BEB-001&cantidad=1");
        pedidos.marcarEntregado("SJO-000001", 45);

        Json.Objeto[] todos = filas(get("/api/pedidos"));
        assertEquals(3, todos.length);
        assertEquals("SJO-000001", todos[0].texto("id"));
        assertEquals("ENTREGADO", todos[0].texto("estado"));
        assertEquals(45, todos[0].entero("minutos"));
        assertTrue(!todos[0].texto("fechaEntrega").isEmpty());
        assertEquals("Agua ×2", todos[0].texto("productos"));
        assertEquals(2, todos[0].entero("unidades"));
        assertEquals("RECHAZADO", todos[1].texto("estado"));
        assertTrue(todos[1].texto("motivo").startsWith("No existe una ruta"), todos[1].texto("motivo"));
        assertEquals(-1, todos[1].entero("minutos"));
        assertEquals("", todos[1].texto("fechaEntrega"));

        Json.Objeto[] pendientes = filas(get("/api/pedidos?estado=PENDIENTE"));
        assertEquals(1, pendientes.length);
        assertEquals("Heredia", pendientes[0].texto("destino"));
        assertEquals("Agua ×2", pendientes[0].texto("productos"));
        assertEquals("SJO", pendientes[0].texto("sedes"));

        assertEquals(1, filas(get("/api/pedidos?estado=entregado")).length);
        assertEquals("SJO-000002", filas(get("/api/pedidos?estado=RECHAZADO"))[0].texto("id"));
        assertEquals(0, filas(get("/api/pedidos?estado=EN_PROCESO")).length);
        assertEquals(3, filas(get("/api/pedidos?estado=")).length);

        HttpResponse<String> desconocido = get("/api/pedidos?estado=PERDIDO");
        assertEquals(400, desconocido.statusCode());
        assertTrue(filas(desconocido)[0].texto("error").contains("Estado desconocido"));
    }

    @Test
    void sinPedidosLasListasSalenVacias() throws Exception {
        HttpResponse<String> r = get("/api/pedidos");
        assertEquals(200, r.statusCode());
        assertEquals(0, filas(r).length);
        assertEquals(0, filas(get("/api/pedidos?estado=PENDIENTE")).length);
    }

    @Test
    void elDetalleDevuelveLasLineasConSuSedeYSubtotal() throws Exception {
        post("/api/pedidos", "destino=Cartago&codigo=BEB-001&cantidad=3&codigo=SNK-001&cantidad=2");

        Json.Objeto[] lineas = filas(get("/api/pedidos/detalle?id=SJO-000001"));

        assertEquals(2, lineas.length);
        assertEquals("BEB-001", lineas[0].texto("codigo"));
        assertEquals(3, lineas[0].entero("cantidad"));
        assertEquals(700, lineas[0].entero("precio"));
        assertEquals(2100, lineas[0].entero("subtotal"));
        assertEquals("SJO", lineas[0].texto("sede"));
        assertEquals("Galletas", lineas[1].texto("nombre"));
        assertEquals("ALA", lineas[1].texto("sede"));
        assertEquals(400, get("/api/pedidos/detalle?id=SJO-999999").statusCode());
        assertEquals(400, get("/api/pedidos/detalle").statusCode());
    }

    @Test
    void losDestinosMarcanLasUbicacionesConRutaYLaSede() throws Exception {
        Json.Objeto[] destinos = filas(get("/api/pedidos/destinos"));

        String[] nombres = new String[destinos.length];
        for (int i = 0; i < destinos.length; i++) {
            nombres[i] = destinos[i].texto("nombre");
            boolean guanacaste = nombres[i].equals("LIB") || nombres[i].equals("Cañas");
            assertEquals(guanacaste ? 0 : 1, destinos[i].entero("alcanzable"), nombres[i]);
            assertEquals(nombres[i].equals("SJO") ? 1 : 0, destinos[i].entero("sede"), nombres[i]);
        }
        assertArrayEquals(grafo.ubicaciones(), nombres);
        assertEquals(13, destinos.length);
    }

    @Test
    void sinGrafoNoHayDestinos() throws Exception {
        servidor.stop(0);
        servidor = ServidorWeb.iniciar(0, "SJO", sanJose, pedidos, null);

        assertEquals(0, filas(get("/api/pedidos/destinos")).length);
    }

    // ---- rutas, métodos y pantallas ----

    @Test
    void losMetodosYRutasEquivocadosDevuelven405O404() throws Exception {
        HttpResponse<String> put = metodo("PUT", "/api/pedidos");
        assertEquals(405, put.statusCode());
        assertEquals("GET, POST", put.headers().firstValue("Allow").orElse(""));
        assertEquals(405, metodo("POST", "/api/pedidos/destinos").statusCode());
        assertEquals(405, metodo("DELETE", "/api/pedidos/detalle").statusCode());
        assertEquals(404, get("/api/pedidos/otra").statusCode());
        assertEquals(404, post("/api/pedidos/otra", "destino=Cartago").statusCode());
    }

    @Test
    void sinGestorDePedidosLasRutasNoExisten() throws Exception {
        servidor.stop(0);
        servidor = ServidorWeb.iniciar(0, "SJO", sanJose);

        assertEquals(404, get("/api/pedidos").statusCode());
        assertEquals(404, get("/api/pedidos/destinos").statusCode());
    }

    @Test
    void lasPantallasDePedidosSeSirven() throws Exception {
        for (String pagina : new String[] {"/pedido-nuevo.html", "/pedidos.html"}) {
            HttpResponse<String> r = get(pagina);
            assertEquals(200, r.statusCode(), pagina);
            assertTrue(r.headers().firstValue("Content-Type").orElse("").startsWith("text/html"), pagina);
            assertTrue(r.body().contains("/comun.js"), pagina);
        }
        String comun = get("/comun.js").body();
        assertTrue(comun.contains("/pedido-nuevo.html") && comun.contains("/pedidos.html"));
    }

    @Test
    void camposDevuelveTodosLosValoresRepetidosEnOrden() {
        assertArrayEquals(new String[] {"A", "B C", ""},
                WebPedidos.campos("codigo=A&x=1&codigo=B+C&codigo", "codigo"));
        assertArrayEquals(new String[0], WebPedidos.campos("", "codigo"));
        assertArrayEquals(new String[0], WebPedidos.campos("x=1", "codigo"));
    }
}

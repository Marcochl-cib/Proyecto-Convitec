package convitec.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sun.net.httpserver.HttpServer;
import convitec.inventario.Inventario;
import convitec.inventario.Json;
import convitec.inventario.Producto;
import convitec.mensajeria.RedMemoria;
import convitec.mensajeria.ServicioMensajeria;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ServidorWebTest {

    private static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};

    private final HttpClient cliente = HttpClient.newHttpClient();
    private Inventario inventario;
    private HttpServer servidor;

    @BeforeEach
    void iniciar() throws Exception {
        inventario = new Inventario(SEDES, "SJO");
        inventario.agregarProducto(new Producto("BEB-001", "Agua", "Sin gas", "Bebidas", 700));
        inventario.entradaExistencias("BEB-001", 10);
        inventario.reservar("PED-1", new String[] {"BEB-001"}, new int[] {3});
        inventario.aplicarCambioRemoto("ALA", inventario.buscarProducto("BEB-001"), 5);
        servidor = ServidorWeb.iniciar(0, "SJO", inventario);
    }

    @AfterEach
    void detener() {
        servidor.stop(0);
    }

    private HttpResponse<String> get(String ruta) throws Exception {
        return cliente.send(HttpRequest.newBuilder(url(ruta)).GET().build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> postEntrada(String formulario) throws Exception {
        return cliente.send(HttpRequest.newBuilder(url("/api/inventario/entrada"))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(formulario)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private URI url(String ruta) {
        return URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + ruta);
    }

    @Test
    void inventarioLocalDevuelveExistenciasReservasYDisponible() throws Exception {
        HttpResponse<String> r = get("/api/inventario/local");
        assertEquals(200, r.statusCode());
        Json.Objeto[] filas = Json.leerArreglo(r.body());
        assertEquals(1, filas.length);
        assertEquals("BEB-001", filas[0].texto("codigo"));
        assertEquals("Bebidas", filas[0].texto("categoria"));
        assertEquals(10, filas[0].entero("existencias"));
        assertEquals(3, filas[0].entero("reservado"));
        assertEquals(7, filas[0].entero("disponible"));
    }

    @Test
    void catalogoTraeUnaColumnaPorSedeYElTotal() throws Exception {
        HttpResponse<String> r = get("/api/catalogo");
        assertEquals(200, r.statusCode());
        Json.Objeto fila = Json.leerArreglo(r.body())[0];
        assertEquals(7, fila.entero("SJO"));
        assertEquals(5, fila.entero("ALA"));
        assertEquals(0, fila.entero("LIB"));
        assertEquals(12, fila.entero("total"));
        assertEquals("Sin gas", fila.texto("descripcion"));
    }

    @Test
    void entradaSumaExistenciasYDevuelveElDisponible() throws Exception {
        HttpResponse<String> r = postEntrada("codigo=BEB-001&cantidad=4");
        assertEquals(200, r.statusCode());
        assertEquals(11, Json.leerArreglo(r.body())[0].entero("disponible"));
        assertEquals(11, inventario.disponibleLocal("BEB-001"));
    }

    @Test
    void entradaInvalidaResponde400SinCambiarElInventario() throws Exception {
        String[] invalidos = {"codigo=NO-EXISTE&cantidad=2", "codigo=BEB-001&cantidad=0",
            "codigo=BEB-001&cantidad=-3", "codigo=BEB-001&cantidad=dos", "codigo=&cantidad=2", "cantidad=2", ""};
        for (String formulario : invalidos) {
            HttpResponse<String> r = postEntrada(formulario);
            assertEquals(400, r.statusCode(), formulario);
            assertTrue(Json.leerArreglo(r.body())[0].texto("error").length() > 0, formulario);
        }
        assertEquals(7, inventario.disponibleLocal("BEB-001"));
    }

    @Test
    void metodoEquivocadoResponde405() throws Exception {
        assertEquals(405, get("/api/inventario/entrada").statusCode());
        assertEquals(405, postEntradaEn("/api/catalogo"));
    }

    private int postEntradaEn(String ruta) throws Exception {
        return cliente.send(HttpRequest.newBuilder(url(ruta)).POST(HttpRequest.BodyPublishers.noBody()).build(),
                HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    @Test
    void sirveLasPantallasYRechazaRutasDesconocidas() throws Exception {
        for (String ruta : new String[] {"/", "/inventario.html", "/catalogo.html", "/entrada.html", "/comun.js"}) {
            assertEquals(200, get(ruta).statusCode(), ruta);
        }
        assertTrue(get("/").headers().firstValue("Content-Type").orElse("").startsWith("text/html"));
        assertEquals(404, get("/no-existe.html").statusCode());
        assertEquals(404, get("/../pom.xml").statusCode());
        assertEquals(404, get("/api/catalogo/extra").statusCode());
    }

    @Test
    void sedeDevuelveElCodigoYLasSedes() throws Exception {
        Json.Objeto sede = Json.leerArreglo(get("/api/sede").body())[0];
        assertEquals("SJO", sede.texto("codigo"));
        assertEquals("LIB,ALA,SJO,LIM", sede.texto("sedes"));
    }

    @Test
    void entradaWebEnUnaSedeApareceEnElCatalogoWebDeOtra() throws Exception {
        RedMemoria red = new RedMemoria(SEDES);
        Producto pan = new Producto("ABA-004", "Pan", "Pan cuadrado", "Abarrotes", 1600);
        Inventario sanJose = new Inventario(SEDES, "SJO");
        Inventario alajuela = new Inventario(SEDES, "ALA");
        sanJose.agregarProducto(pan);
        alajuela.agregarProducto(pan);
        ServicioMensajeria mensajeriaSjo = new ServicioMensajeria(sanJose, red.crear("SJO"), 1000);
        ServicioMensajeria mensajeriaAla = new ServicioMensajeria(alajuela, red.crear("ALA"), 1000);
        mensajeriaSjo.iniciar();
        mensajeriaAla.iniciar();
        HttpServer webSjo = ServidorWeb.iniciar(0, "SJO", sanJose);
        HttpServer webAla = ServidorWeb.iniciar(0, "ALA", alajuela);
        try {
            HttpResponse<String> entrada = cliente.send(HttpRequest.newBuilder(URI.create(
                            "http://127.0.0.1:" + webSjo.getAddress().getPort() + "/api/inventario/entrada"))
                    .POST(HttpRequest.BodyPublishers.ofString("codigo=ABA-004&cantidad=9")).build(),
                    HttpResponse.BodyHandlers.ofString());
            assertEquals(200, entrada.statusCode());

            HttpResponse<String> catalogoAla = cliente.send(HttpRequest.newBuilder(URI.create(
                    "http://127.0.0.1:" + webAla.getAddress().getPort() + "/api/catalogo")).build(),
                    HttpResponse.BodyHandlers.ofString());
            Json.Objeto fila = Json.leerArreglo(catalogoAla.body())[0];
            assertEquals(9, fila.entero("SJO"));
            assertEquals(0, fila.entero("ALA"));
        } finally {
            webSjo.stop(0);
            webAla.stop(0);
            mensajeriaSjo.cerrar();
            mensajeriaAla.cerrar();
        }
    }

    @Test
    void campoFormularioDecodificaYDetectaAusentes() {
        assertEquals("a b&c", ServidorWeb.campoFormulario("x=1&codigo=a+b%26c", "codigo"));
        assertEquals("", ServidorWeb.campoFormulario("codigo", "codigo"));
        assertNull(ServidorWeb.campoFormulario("x=1", "codigo"));
    }
}

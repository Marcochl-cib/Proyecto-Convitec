package convitec.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import convitec.inventario.DisponibilidadGlobal;
import convitec.inventario.Inventario;
import convitec.inventario.Json;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import convitec.distribucion.GrafoDistribucion;
import convitec.pedidos.GestorPedidos;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.UUID;

/**
 * Interfaz web de una sede. Sirve las pantallas de src/main/resources/web y la API JSON que usan.
 * Cada pantalla es un archivo .html en esa carpeta; para agregar una basta con crear el archivo.
 */
public final class ServidorWeb {

    private static final int MAXIMO_CUERPO = 4096;

    private ServidorWeb() {
    }

    public static void main(String[] args) throws IOException {
        iniciar(8080, "SJO");
    }

    public static HttpServer iniciar(int puerto, String sede) throws IOException {
        return iniciar(puerto, sede, null);
    }
    public static HttpServer iniciar(int puerto, String sede, Inventario inventario)
            throws IOException {
        return iniciar(puerto, sede, inventario, null, null);
    }

    public static HttpServer iniciar(int puerto, String sede, Inventario inventario,
            GestorPedidos pedidos, GrafoDistribucion grafo) throws IOException {
        HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", puerto), 0);
        servidor.createContext("/", ServidorWeb::responderArchivo);
        servidor.createContext("/api/sede", intercambio -> atender(intercambio, "/api/sede", "GET",
                () -> new Json.Escritor().objeto().campo("codigo", sede)
                        .campo("sedes", inventario == null ? sede : String.join(",", inventario.sedes()))
                        .terminar()));
        if (inventario != null) {
            servidor.createContext("/api/inventario/local", intercambio -> atender(intercambio,
                    "/api/inventario/local", "GET", () -> inventarioLocal(inventario)));
            servidor.createContext("/api/catalogo", intercambio -> atender(intercambio,
                    "/api/catalogo", "GET", () -> catalogoGlobal(inventario)));
            servidor.createContext("/api/inventario/entrada", intercambio -> atender(intercambio,
                    "/api/inventario/entrada", "POST", () -> registrarEntrada(intercambio, inventario)));
        }
         if (pedidos != null && grafo != null) {
             servidor.createContext("/api/distribucion/recorrido", intercambio -> atender(
                 intercambio, "/api/distribucion/recorrido", "GET",
                 () -> recorridoDistribucion(pedidos, grafo)));            
             servidor.createContext("/api/distribucion/entregar", intercambio -> atender(
                 intercambio, "/api/distribucion/entregar", "POST",
                 () -> procesarEntregas(pedidos, grafo)));
             servidor.createContext("/api/distribucion/historial", intercambio -> atender(
                 intercambio, "/api/distribucion/historial", "GET",
                 () -> historialRecorridos(pedidos)));
        }
        if (pedidos != null) {
            WebPedidos.registrar(servidor, pedidos, grafo);
            WebVentas.registrar(servidor, pedidos);
        }
        servidor.start();
        System.out.println("ConviTEC disponible en http://127.0.0.1:" + servidor.getAddress().getPort() + "/");
        return servidor;
        
    }
    public static String procesarEntregas(GestorPedidos pedidos, GrafoDistribucion grafo) {
        synchronized (pedidos) {
            Json.Escritor json = new Json.Escritor();
            String[] destinos = pedidos.destinosPendientes();

            if (destinos.length == 0) {
                return json.objeto()
                        .campo("tipo", "resumen")
                        .campo("entregados", 0)
                        .campo("minutosTotales", 0)
                        .terminar();
            }
            ZonedDateTime fechaSalida = ZonedDateTime.now(ZoneId.of("America/Costa_Rica"));
            GrafoDistribucion.Recorrido recorrido =
                    grafo.planificar(pedidos.sedeLocal(), destinos);
            long minutosAcumulados = 0;
            int entregados = 0;

            for (GrafoDistribucion.Camino tramo : recorrido.tramos()) {
                minutosAcumulados += tramo.minutos();
                String[] ubicaciones = tramo.ubicaciones();
                String destino = ubicaciones[ubicaciones.length - 1];

                for (var pedido : pedidos.pendientesHacia(destino)) {
                    pedidos.marcarEntregado(pedido.id(), minutosAcumulados);
                    entregados++;
                    json.objeto()
                            .campo("tipo", "entrega")
                            .campo("id", pedido.id())
                            .campo("destino", destino)
                            .campo("camino", String.join(" → ", ubicaciones))
                            .campo("minutos", minutosAcumulados);
                }
            }

            for (String destino : recorrido.destinosInalcanzables()) {
                json.objeto()
                        .campo("tipo", "inalcanzable")
                        .campo("destino", destino);
            }
            System.out.printf(
                    "Recorrido de %s | Pedidos entregados: %d | Tiempo total: %d min%n",
                    pedidos.sedeLocal(),
                    entregados,
                    recorrido.minutosTotales()
            );
            String resultado = json.objeto()
                    .campo("tipo", "resumen")
                    .campo("sede", pedidos.sedeLocal())
                    .campo("fechaSalida", fechaSalida.toOffsetDateTime().toString())
                    .campo("entregados", entregados)
                    .campo("minutosTotales", recorrido.minutosTotales())
                    .terminar();

            if (entregados > 0 && pedidos.carpetaDatos() != null) {
                guardarRecorrido(pedidos.carpetaDatos(), resultado);
            }

            return resultado;
        }
    }
    private static String recorridoDistribucion(GestorPedidos pedidos, GrafoDistribucion grafo) {
        String[] destinos = pedidos.destinosPendientes();
        Json.Escritor json = new Json.Escritor();
        if (destinos.length == 0) {
            return json.objeto()
                    .campo("tipo", "resumen")
                    .campo("minutosTotales", 0)
                    .terminar();
        }

        GrafoDistribucion.Recorrido recorrido = grafo.planificar(pedidos.sedeLocal(), destinos);

        json.objeto()
                .campo("tipo", "resumen")
                .campo("minutosTotales", recorrido.minutosTotales());

        for (GrafoDistribucion.Camino tramo : recorrido.tramos()) {
            String[] ubicaciones = tramo.ubicaciones();
            String destino = ubicaciones[ubicaciones.length - 1];

            StringBuilder ids = new StringBuilder();
            for (var pedido : pedidos.pendientesHacia(destino)) {
                if (ids.length() > 0) {
                    ids.append(", ");
                }
                ids.append(pedido.id());
            }

            json.objeto()
                    .campo("tipo", "tramo")
                    .campo("destino", destino)
                    .campo("camino", String.join(" → ", ubicaciones))
                    .campo("pedidos", ids.toString())
                    .campo("minutos", tramo.minutos());
        }

        for (String destino : recorrido.destinosInalcanzables()) {
            json.objeto()
                    .campo("tipo", "inalcanzable")
                    .campo("destino", destino);
        }

        return json.terminar();
    }

    /** GET /api/inventario/local: una fila por producto con las existencias de esta sede. */
    private static String inventarioLocal(Inventario inventario) {
        Json.Escritor json = new Json.Escritor();
        for (var fila : inventario.consultarLocal()) {
            var producto = fila.producto();
            json.objeto()
                    .campo("codigo", producto.codigo())
                    .campo("nombre", producto.nombre())
                    .campo("categoria", producto.categoria())
                    .campo("precio", producto.precio())
                    .campo("existencias", fila.existencias())
                    .campo("reservado", fila.reservado())
                    .campo("disponible", fila.disponible());
        }
        return json.terminar();
    }

    /** GET /api/catalogo: un campo por código de sede con su disponible, más el total. */
    private static String catalogoGlobal(Inventario inventario) {
        Json.Escritor json = new Json.Escritor();
        for (DisponibilidadGlobal fila : inventario.consultarGlobal()) {
            var producto = fila.producto();
            json.objeto()
                    .campo("codigo", producto.codigo())
                    .campo("nombre", producto.nombre())
                    .campo("descripcion", producto.descripcion())
                    .campo("categoria", producto.categoria())
                    .campo("precio", producto.precio());
            String[] sedes = fila.sedes();
            int[] porSede = fila.porSede();
            for (int i = 0; i < sedes.length; i++) {
                json.campo(sedes[i], porSede[i]);
            }
            json.campo("total", fila.total());
        }
        return json.terminar();
    }

    /** POST /api/inventario/entrada con codigo=...&cantidad=... (formulario). La mensajería difunde el cambio. */
    private static String registrarEntrada(HttpExchange intercambio, Inventario inventario) throws IOException {
        byte[] cuerpo = intercambio.getRequestBody().readNBytes(MAXIMO_CUERPO + 1);
        if (cuerpo.length > MAXIMO_CUERPO) {
            throw new IllegalArgumentException("La solicitud es demasiado grande");
        }
        String formulario = new String(cuerpo, StandardCharsets.UTF_8);
        String codigo = campoFormulario(formulario, "codigo");
        String textoCantidad = campoFormulario(formulario, "cantidad");
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("Elige un producto");
        }
        int cantidad;
        try {
            cantidad = Integer.parseInt(textoCantidad == null ? "" : textoCantidad.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("La cantidad debe ser un número entero mayor que 0");
        }
        codigo = codigo.strip();
        inventario.entradaExistencias(codigo, cantidad);
        return new Json.Escritor().objeto()
                .campo("codigo", codigo)
                .campo("disponible", inventario.disponibleLocal(codigo))
                .terminar();
    }

    /** Valor de un campo de un formulario x-www-form-urlencoded, o null si no viene. */
    static String campoFormulario(String formulario, String nombre) {
        for (String par : formulario.split("&")) {
            int igual = par.indexOf('=');
            String clave = URLDecoder.decode(igual < 0 ? par : par.substring(0, igual), StandardCharsets.UTF_8);
            if (clave.equals(nombre)) {
                return igual < 0 ? "" : URLDecoder.decode(par.substring(igual + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    /** Lo que produce una ruta: el JSON de la respuesta. */
    interface Respuesta {
        String json() throws IOException;
    }

    /** Valida ruta exacta y método; traduce errores de entrada a 400 y de guardado a 500. */
    static void atender(HttpExchange intercambio, String ruta, String metodo, Respuesta respuesta)
            throws IOException {
        try {
            if (!ruta.equals(intercambio.getRequestURI().getPath())) {
                intercambio.sendResponseHeaders(404, -1);
                return;
            }
            if (!metodo.equals(intercambio.getRequestMethod())) {
                intercambio.getResponseHeaders().set("Allow", metodo);
                intercambio.sendResponseHeaders(405, -1);
                return;
            }
            int estado = 200;
            String json;
            try {
                json = respuesta.json();
            } catch (IllegalArgumentException | IllegalStateException e) {
                estado = 400;
                json = error(e.getMessage());
            } catch (UncheckedIOException e) {
                estado = 500;
                json = error("No se pudo guardar el cambio. Intenta de nuevo.");
            }
            enviar(intercambio, estado, "application/json; charset=UTF-8",
                    json.getBytes(StandardCharsets.UTF_8));
        } finally {
            intercambio.close();
        }
    }

    private static String error(String mensaje) {
        return new Json.Escritor().objeto().campo("error", mensaje == null ? "Solicitud inválida" : mensaje)
                .terminar();
    }

    /** Sirve /web/<archivo> del classpath. "/" es index.html. Solo nombres simples: no se puede salir de /web. */
    private static void responderArchivo(HttpExchange intercambio) throws IOException {
        try {
            String ruta = intercambio.getRequestURI().getPath();
            String nombre = "/".equals(ruta) ? "index.html" : ruta.substring(1);
            if (!nombre.matches("[a-z0-9-]+\\.(html|css|js)")) {
                intercambio.sendResponseHeaders(404, -1);
                return;
            }
            if (!"GET".equals(intercambio.getRequestMethod())) {
                intercambio.getResponseHeaders().set("Allow", "GET");
                intercambio.sendResponseHeaders(405, -1);
                return;
            }
            try (InputStream archivo = ServidorWeb.class.getResourceAsStream("/web/" + nombre)) {
                if (archivo == null) {
                    intercambio.sendResponseHeaders(404, -1);
                    return;
                }
                enviar(intercambio, 200, tipo(nombre), archivo.readAllBytes());
            }
        } finally {
            intercambio.close();
        }
    }

    private static String tipo(String nombre) {
        if (nombre.endsWith(".css")) {
            return "text/css; charset=UTF-8";
        }
        if (nombre.endsWith(".js")) {
            return "text/javascript; charset=UTF-8";
        }
        return "text/html; charset=UTF-8";
    }

    private static void enviar(HttpExchange intercambio, int estado, String tipo, byte[] contenido)
            throws IOException {
        intercambio.getResponseHeaders().set("Content-Type", tipo);
        intercambio.getResponseHeaders().set("Cache-Control", "no-store");
        intercambio.sendResponseHeaders(estado, contenido.length);
        intercambio.getResponseBody().write(contenido);
    }
    private static void guardarRecorrido(Path carpetaDatos, String resultado) {
        Path carpetaRecorridos = carpetaDatos.resolve("recorridos");

        try {
            Files.createDirectories(carpetaRecorridos);
            Path archivo = carpetaRecorridos.resolve(UUID.randomUUID() + ".json");
            Files.writeString(archivo, resultado, StandardOpenOption.CREATE_NEW);
        } catch (IOException error) {
            System.err.println("No se pudo guardar el historial del recorrido: "
                    + error.getMessage());
        }
    }
    private static String historialRecorridos(GestorPedidos pedidos) {
        synchronized (pedidos) {
            Path carpetaDatos = pedidos.carpetaDatos();
            if (carpetaDatos == null) {
                return "[]";
            }

            Path carpeta = carpetaDatos.resolve("recorridos");
            if (!Files.exists(carpeta)) {
                return "[]";
            }

            StringBuilder historial = new StringBuilder("[");
            boolean primero = true;

            try (var archivos = Files.newDirectoryStream(carpeta, "*.json")) {
                for (Path archivo : archivos) {
                    if (!Files.isRegularFile(archivo)) {
                        continue;
                    }

                    String recorrido = Files.readString(archivo);
                    if (!primero) {
                        historial.append(',');
                    }
                    historial.append(recorrido);
                    primero = false;
                }
            } catch (IOException error) {
                throw new UncheckedIOException(error);
            }

            return historial.append(']').toString();
        }
    }
}

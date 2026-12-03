package convitec.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import convitec.distribucion.GrafoDistribucion;
import convitec.inventario.Json;
import convitec.pedidos.EstadoPedido;
import convitec.pedidos.GestorPedidos;
import convitec.pedidos.LineaPedido;
import convitec.pedidos.Pedido;
import convitec.pedidos.ResultadoPedido;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;

/**
 * API web de pedidos (persona 3). La usan las pantallas {@code pedido-nuevo.html} y {@code pedidos.html}.
 *
 * <ul>
 *   <li>{@code GET  /api/pedidos[?estado=PENDIENTE|ENTREGADO|RECHAZADO]}: pedidos de la sede, en orden de registro.</li>
 *   <li>{@code POST /api/pedidos}: registra un pedido; formulario
 *       {@code destino=Cartago&codigo=P001&cantidad=2&codigo=P002&cantidad=1} (un par por producto, en orden).</li>
 *   <li>{@code GET  /api/pedidos/detalle?id=SJO-000001}: las líneas de un pedido.</li>
 *   <li>{@code GET  /api/pedidos/destinos}: ubicaciones del grafo, marcando las que tienen ruta desde la sede.</li>
 * </ul>
 *
 * Las rutas están en su propia clase para que cada módulo agregue las suyas sin tocar el mismo archivo;
 * {@link ServidorWeb} solo llama a {@link #registrar}. La validación de ruta y método, y la conversión de
 * errores a 400 o 500, son las de {@link ServidorWeb#atender}.
 */
final class WebPedidos {

    /** Un pedido de 100 productos ocupa unos 3 KB; el límite evita leer cuerpos enormes. */
    static final int MAXIMO_CUERPO = 16 * 1024;

    private static final String PEDIDOS = "/api/pedidos";
    private static final String DETALLE = "/api/pedidos/detalle";
    private static final String DESTINOS = "/api/pedidos/destinos";

    private WebPedidos() {
    }

    /** Agrega las rutas de pedidos al servidor. Sin grafo, la lista de destinos sale vacía. */
    static void registrar(HttpServer servidor, GestorPedidos pedidos, GrafoDistribucion grafo) {
        servidor.createContext(PEDIDOS, intercambio -> {
            String metodo = intercambio.getRequestMethod();
            if ("POST".equals(metodo)) {
                ServidorWeb.atender(intercambio, PEDIDOS, "POST", () -> registrarPedido(intercambio, pedidos));
            } else if ("GET".equals(metodo) || !PEDIDOS.equals(intercambio.getRequestURI().getPath())) {
                ServidorWeb.atender(intercambio, PEDIDOS, "GET", () -> listar(intercambio, pedidos));
            } else {
                rechazarMetodo(intercambio, "GET, POST");
            }
        });
        servidor.createContext(DETALLE, intercambio -> ServidorWeb.atender(intercambio, DETALLE, "GET",
                () -> detalle(intercambio, pedidos)));
        servidor.createContext(DESTINOS, intercambio -> ServidorWeb.atender(intercambio, DESTINOS, "GET",
                () -> destinos(pedidos, grafo)));
    }

    // ---- GET /api/pedidos ----

    /** Una fila por pedido. {@code productos} es un resumen legible; el detalle está en /api/pedidos/detalle. */
    private static String listar(HttpExchange intercambio, GestorPedidos pedidos) {
        String estado = parametro(intercambio, "estado");
        Pedido[] lista;
        if (estado == null || estado.isBlank()) {
            lista = pedidos.historial();
        } else {
            EstadoPedido elegido = estado(estado.strip());
            lista = switch (elegido) {
                case PENDIENTE -> pedidos.pendientes();
                case ENTREGADO -> pedidos.entregados();
                default -> conEstado(pedidos.historial(), elegido);
            };
        }
        Json.Escritor json = new Json.Escritor();
        for (Pedido pedido : lista) {
            json.objeto()
                    .campo("id", pedido.id())
                    .campo("fecha", pedido.fecha().toString())
                    .campo("destino", pedido.destino())
                    .campo("estado", pedido.estado().name())
                    .campo("monto", pedido.monto())
                    .campo("unidades", unidades(pedido))
                    .campo("productos", resumen(pedido))
                    .campo("sedes", String.join(",", pedido.sedesProveedoras()))
                    .campo("motivo", pedido.motivo())
                    .campo("fechaEntrega", pedido.fechaEntrega() == null ? "" : pedido.fechaEntrega().toString())
                    .campo("minutos", pedido.minutosTraslado());
        }
        return json.terminar();
    }

    private static EstadoPedido estado(String texto) {
        for (EstadoPedido estado : EstadoPedido.values()) {
            if (estado.name().equalsIgnoreCase(texto)) {
                return estado;
            }
        }
        throw new IllegalArgumentException("Estado desconocido: " + texto
                + ". Usa PENDIENTE, ENTREGADO, RECHAZADO o EN_PROCESO");
    }

    private static Pedido[] conEstado(Pedido[] lista, EstadoPedido estado) {
        int cantidad = 0;
        for (Pedido pedido : lista) {
            if (pedido.estado() == estado) {
                cantidad++;
            }
        }
        Pedido[] resultado = new Pedido[cantidad];
        int i = 0;
        for (Pedido pedido : lista) {
            if (pedido.estado() == estado) {
                resultado[i++] = pedido;
            }
        }
        return resultado;
    }

    private static long unidades(Pedido pedido) {
        long total = 0;
        for (LineaPedido linea : pedido.lineas()) {
            total += linea.cantidad();
        }
        return total;
    }

    /** "Agua ×3, Café ×1". */
    private static String resumen(Pedido pedido) {
        StringBuilder texto = new StringBuilder();
        for (LineaPedido linea : pedido.lineas()) {
            if (!texto.isEmpty()) {
                texto.append(", ");
            }
            texto.append(linea.nombre()).append(" ×").append(linea.cantidad());
        }
        return texto.toString();
    }

    // ---- POST /api/pedidos ----

    /**
     * Registra el pedido. Responde 200 tanto si se aceptó como si se rechazó (el rechazo es un resultado
     * normal, con su motivo); 400 si el formulario es inválido.
     */
    private static String registrarPedido(HttpExchange intercambio, GestorPedidos pedidos) throws IOException {
        byte[] cuerpo = intercambio.getRequestBody().readNBytes(MAXIMO_CUERPO + 1);
        if (cuerpo.length > MAXIMO_CUERPO) {
            throw new IllegalArgumentException("El pedido es demasiado grande");
        }
        String formulario = new String(cuerpo, StandardCharsets.UTF_8);
        String destino = ServidorWeb.campoFormulario(formulario, "destino");
        String[] codigos = campos(formulario, "codigo");
        String[] textos = campos(formulario, "cantidad");
        if (destino == null || destino.isBlank()) {
            throw new IllegalArgumentException("Elige el punto de entrega");
        }
        if (codigos.length == 0) {
            throw new IllegalArgumentException("Agrega al menos un producto");
        }
        if (codigos.length != textos.length) {
            throw new IllegalArgumentException("Cada producto debe tener su cantidad");
        }
        int[] cantidades = new int[textos.length];
        for (int i = 0; i < textos.length; i++) {
            if (codigos[i].isBlank()) {
                throw new IllegalArgumentException("Elige el producto de la fila " + (i + 1));
            }
            try {
                cantidades[i] = Integer.parseInt(textos[i].strip());
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("La cantidad de " + codigos[i].strip()
                        + " debe ser un número entero mayor que 0");
            }
        }
        ResultadoPedido resultado = pedidos.registrarPedido(destino, codigos, cantidades);
        Pedido pedido = resultado.pedido();
        return new Json.Escritor().objeto()
                .campo("aceptado", resultado.aceptado() ? 1 : 0)
                .campo("id", pedido.id())
                .campo("estado", pedido.estado().name())
                .campo("monto", pedido.monto())
                .campo("sedes", String.join(",", pedido.sedesProveedoras()))
                .campo("mensaje", resultado.mensaje())
                .terminar();
    }

    /** Todos los valores de un campo repetido del formulario, en el orden en que vienen. */
    static String[] campos(String formulario, String nombre) {
        if (formulario.isEmpty()) {
            return new String[0];
        }
        String[] pares = formulario.split("&");
        String[] valores = new String[pares.length];
        int cantidad = 0;
        for (String par : pares) {
            int igual = par.indexOf('=');
            String clave = URLDecoder.decode(igual < 0 ? par : par.substring(0, igual), StandardCharsets.UTF_8);
            if (clave.equals(nombre)) {
                valores[cantidad++] = igual < 0 ? "" : URLDecoder.decode(par.substring(igual + 1), StandardCharsets.UTF_8);
            }
        }
        String[] resultado = new String[cantidad];
        System.arraycopy(valores, 0, resultado, 0, cantidad);
        return resultado;
    }

    // ---- GET /api/pedidos/detalle ----

    private static String detalle(HttpExchange intercambio, GestorPedidos pedidos) {
        String id = parametro(intercambio, "id");
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Indica el pedido con ?id=");
        }
        Pedido pedido = pedidos.buscar(id);
        if (pedido == null) {
            throw new IllegalArgumentException("Pedido inexistente: " + id.strip());
        }
        Json.Escritor json = new Json.Escritor();
        for (LineaPedido linea : pedido.lineas()) {
            json.objeto()
                    .campo("codigo", linea.codigo())
                    .campo("nombre", linea.nombre())
                    .campo("cantidad", linea.cantidad())
                    .campo("precio", linea.precioUnitario())
                    .campo("subtotal", linea.subtotal())
                    .campo("sede", linea.sedeProveedora());
        }
        return json.terminar();
    }

    // ---- GET /api/pedidos/destinos ----

    /**
     * Todas las ubicaciones, con {@code alcanzable} = 1 si hay camino desde la sede y {@code sede} = 1 para
     * la ubicación de la propia sede. Las inalcanzables también se listan: elegir una muestra el rechazo
     * con la liberación de reservas, como pide el enunciado.
     */
    private static String destinos(GestorPedidos pedidos, GrafoDistribucion grafo) {
        Json.Escritor json = new Json.Escritor();
        if (grafo == null) {
            return json.terminar();
        }
        String sede = pedidos.sedeLocal();
        String[] ubicaciones = grafo.ubicaciones();
        boolean sedeEnGrafo = false;
        for (String ubicacion : ubicaciones) {
            sedeEnGrafo |= ubicacion.equals(sede);
        }
        for (String ubicacion : ubicaciones) {
            json.objeto()
                    .campo("nombre", ubicacion)
                    .campo("alcanzable", sedeEnGrafo && grafo.esAlcanzable(sede, ubicacion) ? 1 : 0)
                    .campo("sede", ubicacion.equals(sede) ? 1 : 0);
        }
        return json.terminar();
    }

    // ---- apoyo ----

    private static String parametro(HttpExchange intercambio, String nombre) {
        String consulta = intercambio.getRequestURI().getRawQuery();
        return consulta == null ? null : ServidorWeb.campoFormulario(consulta, nombre);
    }

    private static void rechazarMetodo(HttpExchange intercambio, String permitidos) throws IOException {
        try {
            intercambio.getResponseHeaders().set("Allow", permitidos);
            intercambio.sendResponseHeaders(405, -1);
        } finally {
            intercambio.close();
        }
    }
}

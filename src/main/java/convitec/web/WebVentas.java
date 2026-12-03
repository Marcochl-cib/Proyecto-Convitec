package convitec.web;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import convitec.inventario.Json;
import convitec.pedidos.GestorPedidos;
import convitec.pedidos.LineaPedido;
import convitec.pedidos.Pedido;
import convitec.ventas.EstadisticasVentas;
import convitec.ventas.EstadisticasVentas.ProductoEstrella;

/**
 * API web de ventas y estadísticas (persona 5). La usa la pantalla {@code ventas.html}.
 *
 * <ul>
 *   <li>{@code GET /api/ventas}: historial de ventas de la sede (pedidos entregados), en orden de registro.
 *       Las líneas de cada pedido salen en {@code /api/pedidos/detalle?id=...}.</li>
 *   <li>{@code GET /api/ventas/resumen}: un objeto con los totales y el producto estrella por ingresos.</li>
 *   <li>{@code GET /api/ventas/peores[?n=5]}: los n pedidos entregados de menor rendimiento
 *       (monto / minutos de traslado), del peor al mejor.</li>
 * </ul>
 *
 * Mismo esquema que {@link WebPedidos}: {@link ServidorWeb} solo llama a {@link #registrar}.
 */
final class WebVentas {

    static final int PEORES_POR_DEFECTO = 5;
    static final int PEORES_MAXIMO = 50;

    private static final String VENTAS = "/api/ventas";
    private static final String RESUMEN = "/api/ventas/resumen";
    private static final String PEORES = "/api/ventas/peores";

    private WebVentas() {
    }

    static void registrar(HttpServer servidor, GestorPedidos pedidos) {
        servidor.createContext(VENTAS, intercambio -> ServidorWeb.atender(intercambio, VENTAS, "GET",
                () -> historial(pedidos)));
        servidor.createContext(RESUMEN, intercambio -> ServidorWeb.atender(intercambio, RESUMEN, "GET",
                () -> resumen(pedidos)));
        servidor.createContext(PEORES, intercambio -> ServidorWeb.atender(intercambio, PEORES, "GET",
                () -> peores(intercambio, pedidos)));
    }

    /** Una fila por pedido entregado. */
    private static String historial(GestorPedidos pedidos) {
        Json.Escritor json = new Json.Escritor();
        for (Pedido pedido : pedidos.entregados()) {
            fila(json, pedido);
        }
        return json.terminar();
    }

    /** Un solo objeto; sin ventas, los campos del producto estrella salen vacíos y en 0. */
    private static String resumen(GestorPedidos pedidos) {
        Pedido[] entregados = pedidos.entregados();
        ProductoEstrella estrella = EstadisticasVentas.productoEstrella(entregados);
        return new Json.Escritor().objeto()
                .campo("pedidos", entregados.length)
                .campo("unidades", EstadisticasVentas.unidadesTotales(entregados))
                .campo("ingresos", EstadisticasVentas.ingresosTotales(entregados))
                .campo("estrellaCodigo", estrella == null ? "" : estrella.codigo())
                .campo("estrellaNombre", estrella == null ? "" : estrella.nombre())
                .campo("estrellaUnidades", estrella == null ? 0 : estrella.unidades())
                .campo("estrellaIngresos", estrella == null ? 0 : estrella.ingresos())
                .terminar();
    }

    private static String peores(HttpExchange intercambio, GestorPedidos pedidos) {
        int cantidad = cantidad(intercambio);
        Json.Escritor json = new Json.Escritor();
        for (Pedido pedido : EstadisticasVentas.peoresPedidos(pedidos.entregados(), cantidad)) {
            fila(json, pedido);
        }
        return json.terminar();
    }

    private static int cantidad(HttpExchange intercambio) {
        String consulta = intercambio.getRequestURI().getRawQuery();
        String texto = consulta == null ? null : ServidorWeb.campoFormulario(consulta, "n");
        if (texto == null || texto.isBlank()) {
            return PEORES_POR_DEFECTO;
        }
        int cantidad;
        try {
            cantidad = Integer.parseInt(texto.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("n debe ser un número entero entre 1 y " + PEORES_MAXIMO);
        }
        if (cantidad < 1 || cantidad > PEORES_MAXIMO) {
            throw new IllegalArgumentException("n debe ser un número entero entre 1 y " + PEORES_MAXIMO);
        }
        return cantidad;
    }

    /**
     * Campos de un pedido entregado. {@code rendimiento} son colones por minuto, redondeado; con traslado de
     * 0 minutos no hay división y sale 0 (la pantalla lo muestra como "inmediato" mirando {@code minutos}).
     */
    private static void fila(Json.Escritor json, Pedido pedido) {
        long minutos = pedido.minutosTraslado();
        double rendimiento = pedido.rendimiento();
        json.objeto()
                .campo("id", pedido.id())
                .campo("fecha", pedido.fecha().toString())
                .campo("fechaEntrega", pedido.fechaEntrega().toString())
                .campo("destino", pedido.destino())
                .campo("productos", resumen(pedido))
                .campo("unidades", unidades(pedido))
                .campo("monto", pedido.monto())
                .campo("minutos", minutos)
                .campo("rendimiento", Double.isInfinite(rendimiento) ? 0 : Math.round(rendimiento));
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
}

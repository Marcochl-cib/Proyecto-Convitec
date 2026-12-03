package convitec.ventas;

import convitec.inventario.ArbolAVL;
import convitec.pedidos.LineaPedido;
import convitec.pedidos.Pedido;

/**
 * Estadísticas de ventas de una sede (persona 5). Trabajan sobre los pedidos ENTREGADOS, que son el
 * historial de ventas ({@code GestorPedidos.entregados()}).
 *
 * <ul>
 *   <li><b>Producto estrella</b>: el producto con más ingresos (cantidad × precio unitario sumado en
 *       todos los pedidos entregados). Se acumula en un {@link ArbolAVL} por código de producto.</li>
 *   <li><b>Peores pedidos</b>: los de menor rendimiento = monto / minutos de traslado. Un traslado de
 *       0 minutos tiene rendimiento infinito, así que nunca es de los peores salvo que no haya otros.</li>
 * </ul>
 *
 * Sin {@code List}, {@code Map} ni {@code sort} del lenguaje: la selección de los peores es una
 * inserción ordenada en un arreglo de tamaño fijo, O(n·k) con k = cuántos se piden.
 */
public final class EstadisticasVentas {

    /** Producto con más ingresos y lo que sumó. */
    public record ProductoEstrella(String codigo, String nombre, long unidades, long ingresos) {
    }

    /** Totales de un producto mientras se recorren las ventas. */
    private static final class Acumulado {
        private final String codigo;
        private final String nombre;
        private long unidades;
        private long ingresos;

        private Acumulado(String codigo, String nombre) {
            this.codigo = codigo;
            this.nombre = nombre;
        }
    }

    private EstadisticasVentas() {
    }

    /** Suma de los montos de los pedidos. */
    public static long ingresosTotales(Pedido[] entregados) {
        long total = 0;
        for (Pedido pedido : entregados) {
            total += pedido.monto();
        }
        return total;
    }

    /** Unidades vendidas en todos los pedidos. */
    public static long unidadesTotales(Pedido[] entregados) {
        long total = 0;
        for (Pedido pedido : entregados) {
            for (LineaPedido linea : pedido.lineas()) {
                total += linea.cantidad();
            }
        }
        return total;
    }

    /**
     * Producto con mayores ingresos, o null si no hay ventas. Si dos empatan gana el de código menor.
     */
    public static ProductoEstrella productoEstrella(Pedido[] entregados) {
        ArbolAVL<Acumulado> porProducto = new ArbolAVL<>();
        for (Pedido pedido : entregados) {
            for (LineaPedido linea : pedido.lineas()) {
                Acumulado acumulado = porProducto.buscar(linea.codigo());
                if (acumulado == null) {
                    acumulado = new Acumulado(linea.codigo(), linea.nombre());
                    porProducto.insertar(linea.codigo(), acumulado);
                }
                acumulado.unidades += linea.cantidad();
                acumulado.ingresos += linea.subtotal();
            }
        }
        // En orden de código: con ">" estricto, un empate se queda con el código menor.
        Acumulado mejor = null;
        for (Acumulado acumulado : porProducto.enOrden(new Acumulado[porProducto.tamano()])) {
            if (mejor == null || acumulado.ingresos > mejor.ingresos) {
                mejor = acumulado;
            }
        }
        return mejor == null ? null
                : new ProductoEstrella(mejor.codigo, mejor.nombre, mejor.unidades, mejor.ingresos);
    }

    /**
     * Los {@code cantidad} pedidos de menor rendimiento, del peor al mejor. Si hay menos pedidos, devuelve
     * todos. Con rendimiento igual, va primero el id menor.
     *
     * @param entregados pedidos en estado ENTREGADO
     * @throws IllegalArgumentException si la cantidad es negativa
     */
    public static Pedido[] peoresPedidos(Pedido[] entregados, int cantidad) {
        if (cantidad < 0) {
            throw new IllegalArgumentException("La cantidad de pedidos no puede ser negativa");
        }
        Pedido[] peores = new Pedido[Math.min(cantidad, entregados.length)];
        int usados = 0;
        for (Pedido pedido : entregados) {
            int posicion = usados;
            while (posicion > 0 && esPeor(pedido, peores[posicion - 1])) {
                posicion--;
            }
            if (posicion >= peores.length) {
                continue; // no entra entre los peores
            }
            for (int i = Math.min(usados, peores.length - 1); i > posicion; i--) {
                peores[i] = peores[i - 1];
            }
            peores[posicion] = pedido;
            if (usados < peores.length) {
                usados++;
            }
        }
        return peores;
    }

    /** a va antes que b: menor rendimiento, y a igual rendimiento el id menor. */
    private static boolean esPeor(Pedido a, Pedido b) {
        double ra = a.rendimiento();
        double rb = b.rendimiento();
        if (ra != rb) {
            return ra < rb;
        }
        return a.id().compareTo(b.id()) < 0;
    }
}

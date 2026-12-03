package convitec.pedidos;

import convitec.inventario.ArbolAVL;
import convitec.inventario.DisponibilidadGlobal;
import convitec.inventario.Inventario;
import convitec.inventario.Producto;
import convitec.mensajeria.ServicioMensajeria;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Gestión de pedidos de una sede (persona 3).
 *
 * <p>Registrar un pedido sigue el orden del enunciado:
 * <ol>
 *   <li>Elegir qué sede surte cada producto con el catálogo global: primero la sede local; si no le
 *       alcanza, la sede con más unidades disponibles. Cada línea la surte una sola sede.</li>
 *   <li>Reservar en cada sede proveedora con {@link ServicioMensajeria#reservarEn} (todo o nada por sede).</li>
 *   <li>Validar que exista una ruta desde la sede hasta el destino ({@link ValidadorRuta}).</li>
 *   <li>Si todo salió bien, confirmar en todas las sedes (las existencias se descuentan) y dejar el
 *       pedido pendiente de entrega. Si algo falló, liberar en todas las sedes consultadas y rechazar
 *       el pedido completo con el motivo.</li>
 * </ol>
 *
 * <p>Estructuras propias: el historial y los pendientes son dos {@link ArbolAVL} indexados por id.
 * Los ids llevan el número con ceros a la izquierda ({@code SJO-000042}), así el recorrido en orden
 * del árbol devuelve los pedidos en el orden en que se registraron, sin ordenar.
 *
 * <p>Persistencia en {@code datos/<SEDE>/pedidos.json}. El pedido se guarda como {@code EN_PROCESO}
 * antes de reservar y como {@code PENDIENTE} antes de confirmar; si la sede se cae a la mitad,
 * {@link #recuperarPedidosInterrumpidos()} termina el trabajo al reiniciar.
 *
 * <p>Los métodos públicos son {@code synchronized}: la web registra pedidos mientras distribución los
 * marca como entregados.
 */
public final class GestorPedidos {

    private static final Logger LOG = Logger.getLogger(GestorPedidos.class.getName());
    private static final int DIGITOS_ID = 6;

    private final Inventario inventario;
    private final ServicioMensajeria mensajeria;
    private final ValidadorRuta validador;
    private final Clock reloj;
    private final String sedeLocal;
    private final ArbolAVL<Pedido> historial = new ArbolAVL<>();
    private final ArbolAVL<Pedido> pendientes = new ArbolAVL<>();
    private final PersistenciaPedidos persistencia;
    private final Path carpetaDatos;
    private int siguienteNumero = 1;

    /** Gestor solo en memoria (pruebas). */
    public GestorPedidos(Inventario inventario, ServicioMensajeria mensajeria, ValidadorRuta validador) {
        this(inventario, mensajeria, validador, null, Clock.systemDefaultZone());
    }

    /**
     * Gestor persistente: carga {@code pedidos.json} de la carpeta (si existe) y guarda ahí cada cambio.
     * Después de iniciar la mensajería, llamar {@link #recuperarPedidosInterrumpidos()}.
     *
     * @throws IllegalStateException si el archivo es inconsistente
     */
    public GestorPedidos(Inventario inventario, ServicioMensajeria mensajeria, ValidadorRuta validador,
            Path carpetaDatos) throws IOException {
        this(inventario, mensajeria, validador, carpetaDatos, Clock.systemDefaultZone());
    }

    GestorPedidos(Inventario inventario, ServicioMensajeria mensajeria, ValidadorRuta validador,
            Path carpetaDatos, Clock reloj) {
        if (inventario == null || mensajeria == null || validador == null || reloj == null) {
            throw new IllegalArgumentException("El inventario, la mensajería y el validador de rutas son obligatorios");
        }
        this.inventario = inventario;
        this.mensajeria = mensajeria;
        this.validador = validador;
        this.reloj = reloj;
        this.sedeLocal = inventario.sedeLocal();
        this.carpetaDatos = carpetaDatos;
        if (carpetaDatos == null) {
            persistencia = null;
            return;
        }
        try {
            persistencia = new PersistenciaPedidos(carpetaDatos);
            for (Pedido pedido : persistencia.cargar()) {
                cargar(pedido);
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        } catch (IllegalArgumentException | IllegalStateException error) {
            throw new IllegalStateException("Datos de pedidos inconsistentes en " + carpetaDatos.getFileName()
                    + ": " + error.getMessage(), error);
        }
    }

    public String sedeLocal() {
        return sedeLocal;
    }
    public Path carpetaDatos() {
        return carpetaDatos;
}
    // ---- registrar ----

    /**
     * Registra un pedido con uno o varios productos hacia un destino. Los códigos repetidos se suman.
     * Devuelve un resultado aceptado o rechazado con un mensaje para mostrar; en ambos casos el pedido
     * queda en el historial.
     *
     * @param destino ubicación de entrega, con el nombre que usa el grafo
     * @throws IllegalArgumentException si las líneas son inválidas o un producto no existe en el catálogo
     * @throws UncheckedIOException si no se pudo guardar el pedido (no se reservó nada)
     */
    public synchronized ResultadoPedido registrarPedido(String destino, String[] codigos, int[] cantidades) {
        if (destino == null || destino.isBlank()) {
            throw new IllegalArgumentException("Debe indicar el punto de entrega");
        }
        String[] faltante = new String[1];
        LineaPedido[] lineas = armarLineas(codigos, cantidades, faltante);
        Pedido pedido = new Pedido(nuevoId(), LocalDateTime.now(reloj).withNano(0), sedeLocal, destino.strip(),
                lineas);
        historial.insertar(pedido.id(), pedido);
        try {
            guardar();
        } catch (UncheckedIOException error) {
            historial.eliminar(pedido.id());
            throw error;
        }

        if (faltante[0] != null) {
            return rechazar(pedido, new String[0], faltante[0]);
        }

        String[] proveedoras = pedido.sedesProveedoras();
        for (int i = 0; i < proveedoras.length; i++) {
            if (!reservarEn(proveedoras[i], pedido)) {
                return rechazar(pedido, consultadas(proveedoras, i + 1), "la sede " + proveedoras[i]
                        + " no pudo apartar los productos (ya no tiene existencias suficientes o no respondió"
                        + " a tiempo). Se liberaron todas las reservas");
            }
        }

        String sinRuta = validarRuta(pedido.destino());
        if (sinRuta != null) {
            return rechazar(pedido, proveedoras, sinRuta + ". Se liberaron todas las reservas");
        }

        pedido.aceptar();
        pendientes.insertar(pedido.id(), pedido);
        try {
            guardar();
        } catch (UncheckedIOException error) {
            pendientes.eliminar(pedido.id());
            pedido.restaurar(EstadoPedido.EN_PROCESO, "", false, null, -1);
            return rechazar(pedido, proveedoras, "no se pudo guardar el pedido. Se liberaron todas las reservas");
        }
        confirmarEnTodas(pedido);
        return new ResultadoPedido(true, pedido.copia(), "Pedido " + pedido.id() + " aceptado: "
                + unidades(lineas) + " unidad(es) hacia " + pedido.destino() + " por " + colones(pedido.monto())
                + ". Sedes proveedoras: " + String.join(", ", proveedoras) + ".");
    }

    /**
     * Suma códigos repetidos, valida que existan y elige la sede proveedora de cada línea. Si alguna
     * línea no la puede surtir ninguna sede, deja la explicación en {@code faltante[0]}.
     */
    private LineaPedido[] armarLineas(String[] codigos, int[] cantidades, String[] faltante) {
        if (codigos == null || cantidades == null || codigos.length == 0 || codigos.length != cantidades.length) {
            throw new IllegalArgumentException("El pedido debe tener al menos un producto con su cantidad");
        }
        String[] unicos = new String[codigos.length];
        int[] sumas = new int[codigos.length];
        int cantidad = 0;
        for (int i = 0; i < codigos.length; i++) {
            if (codigos[i] == null || codigos[i].isBlank()) {
                throw new IllegalArgumentException("Hay un producto sin código");
            }
            if (cantidades[i] <= 0) {
                throw new IllegalArgumentException("La cantidad de " + codigos[i].strip() + " debe ser positiva");
            }
            String codigo = codigos[i].strip();
            int j = Pedido.posicion(unicos, cantidad, codigo);
            if (j < 0) {
                unicos[cantidad] = codigo;
                sumas[cantidad++] = cantidades[i];
            } else {
                sumas[j] = Math.addExact(sumas[j], cantidades[i]);
            }
        }
        LineaPedido[] lineas = new LineaPedido[cantidad];
        for (int i = 0; i < cantidad; i++) {
            DisponibilidadGlobal disponibilidad = inventario.disponibilidadGlobal(unicos[i]);
            if (disponibilidad == null) {
                throw new IllegalArgumentException("Producto inexistente: " + unicos[i]);
            }
            Producto producto = disponibilidad.producto();
            String sede = elegirSede(disponibilidad, sumas[i]);
            if (sede == null && faltante[0] == null) {
                faltante[0] = sinExistencias(producto, sumas[i], disponibilidad);
            }
            // Sin sede posible se anota la local; el pedido se rechaza antes de reservar.
            lineas[i] = new LineaPedido(producto.codigo(), producto.nombre(), sumas[i], producto.precio(),
                    sede == null ? sedeLocal : sede);
        }
        return lineas;
    }

    /**
     * La sede local si le alcanza; si no, la sede con más unidades entre las que alcanzan (en empate,
     * la primera en la lista de sedes). Null si ninguna sede tiene la cantidad completa.
     */
    private String elegirSede(DisponibilidadGlobal disponibilidad, int cantidad) {
        if (disponibilidad.disponibleEn(sedeLocal) >= cantidad) {
            return sedeLocal;
        }
        String[] sedes = disponibilidad.sedes();
        int[] porSede = disponibilidad.porSede();
        String mejor = null;
        int mayor = -1;
        for (int i = 0; i < sedes.length; i++) {
            if (!sedes[i].equals(sedeLocal) && porSede[i] >= cantidad && porSede[i] > mayor) {
                mejor = sedes[i];
                mayor = porSede[i];
            }
        }
        return mejor;
    }

    private static String sinExistencias(Producto producto, int pedida, DisponibilidadGlobal disponibilidad) {
        int maximo = 0;
        for (int cantidad : disponibilidad.porSede()) {
            maximo = Math.max(maximo, cantidad);
        }
        return "no hay suficientes unidades de " + producto.nombre() + " (" + producto.codigo()
                + ") en ninguna sede: se pidieron " + pedida + " y lo máximo en una sede es " + maximo;
    }

    /** Reserva en una sede las líneas que le tocan. Un error inesperado cuenta como reserva fallida. */
    private boolean reservarEn(String sede, Pedido pedido) {
        LineaPedido[] lineas = pedido.lineas();
        int cantidad = 0;
        for (LineaPedido linea : lineas) {
            if (linea.sedeProveedora().equals(sede)) {
                cantidad++;
            }
        }
        String[] codigos = new String[cantidad];
        int[] cantidades = new int[cantidad];
        int k = 0;
        for (LineaPedido linea : lineas) {
            if (linea.sedeProveedora().equals(sede)) {
                codigos[k] = linea.codigo();
                cantidades[k++] = linea.cantidad();
            }
        }
        try {
            return mensajeria.reservarEn(sede, pedido.id(), codigos, cantidades);
        } catch (RuntimeException error) {
            LOG.log(Level.WARNING, "Falló la reserva del pedido " + pedido.id() + " en " + sede, error);
            return false;
        }
    }

    /** Null si hay ruta; si no, la explicación del rechazo. */
    private String validarRuta(String destino) {
        try {
            if (validador.esAlcanzable(sedeLocal, destino)) {
                return null;
            }
            return "no existe una ruta de entrega desde la sede " + sedeLocal + " hasta " + destino;
        } catch (IllegalArgumentException error) {
            return "el destino no es válido (" + error.getMessage() + ")";
        } catch (RuntimeException error) {
            LOG.log(Level.WARNING, "Falló la validación de la ruta hacia " + destino, error);
            return "no se pudo validar la ruta hacia " + destino;
        }
    }

    private static String[] consultadas(String[] proveedoras, int cantidad) {
        String[] resultado = new String[cantidad];
        System.arraycopy(proveedoras, 0, resultado, 0, cantidad);
        return resultado;
    }

    /** Libera en todas las sedes indicadas (incluida la que falló) y deja el pedido rechazado. */
    private ResultadoPedido rechazar(Pedido pedido, String[] sedesALiberar, String motivo) {
        liberarEn(sedesALiberar, pedido.id());
        String texto = Character.toUpperCase(motivo.charAt(0)) + motivo.substring(1) + ".";
        pedido.rechazar(texto);
        guardarSinFallar();
        return new ResultadoPedido(false, pedido.copia(), "Pedido " + pedido.id() + " rechazado: " + motivo + ".");
    }

    private void liberarEn(String[] sedes, String idPedido) {
        for (String sede : sedes) {
            try {
                if (!mensajeria.liberarEn(sede, idPedido) && !sede.equals(sedeLocal)) {
                    LOG.warning("No se pudo enviar la liberación del pedido " + idPedido + " a " + sede);
                }
            } catch (RuntimeException error) {
                LOG.log(Level.WARNING, "Falló la liberación del pedido " + idPedido + " en " + sede, error);
            }
        }
    }

    /**
     * Envía la confirmación a cada sede proveedora. Solo marca el pedido como confirmado si todas se
     * enviaron; si RabbitMQ falló, {@link #recuperarPedidosInterrumpidos()} las reintenta al reiniciar.
     * En la sede local, false significa que ya no había reserva (ya se confirmó), así que cuenta como hecho.
     */
    private void confirmarEnTodas(Pedido pedido) {
        boolean todas = true;
        for (String sede : pedido.sedesProveedoras()) {
            try {
                if (!mensajeria.confirmarEn(sede, pedido.id()) && !sede.equals(sedeLocal)) {
                    todas = false;
                    LOG.warning("No se pudo enviar la confirmación del pedido " + pedido.id() + " a " + sede
                            + "; se reintentará al reiniciar la sede");
                }
            } catch (RuntimeException error) {
                todas = false;
                LOG.log(Level.WARNING, "Falló la confirmación del pedido " + pedido.id() + " en " + sede, error);
            }
        }
        if (todas) {
            pedido.marcarConfirmado();
            guardarSinFallar();
        }
    }

    // ---- reinicio ----

    /**
     * Termina los pedidos que quedaron a medias si la sede se cerró mientras se registraban. Llamar una
     * vez al iniciar, después de {@code mensajeria.iniciar()}.
     * <ul>
     *   <li>{@code EN_PROCESO}: libera sus reservas en todas las sedes proveedoras y lo rechaza.</li>
     *   <li>{@code PENDIENTE} sin confirmar: vuelve a enviar las confirmaciones (confirmar es idempotente).</li>
     * </ul>
     *
     * @return cuántos pedidos se recuperaron
     */
    public synchronized int recuperarPedidosInterrumpidos() {
        Pedido[] todos = historial.enOrden(new Pedido[historial.tamano()]);
        int recuperados = 0;
        for (Pedido pedido : todos) {
            if (pedido.estado() == EstadoPedido.EN_PROCESO) {
                liberarEn(pedido.sedesProveedoras(), pedido.id());
                pedido.rechazar("La sede se cerró mientras se registraba el pedido. Se liberaron sus reservas.");
                recuperados++;
            } else if (pedido.estado() == EstadoPedido.PENDIENTE && !pedido.confirmado()) {
                confirmarEnTodas(pedido);
                recuperados++;
            }
        }
        if (recuperados > 0) {
            guardarSinFallar();
            LOG.info("Se recuperaron " + recuperados + " pedido(s) interrumpidos");
        }
        return recuperados;
    }

    // ---- entregas (persona 4) ----

    /**
     * Marca un pedido pendiente como entregado, con la fecha actual y los minutos de traslado que le
     * asigna el recorrido. Desde ese momento cuenta como venta de la sede.
     *
     * @param minutosTraslado tiempo de traslado del pedido (0 si el destino es la misma sede)
     * @return copia del pedido entregado
     * @throws IllegalArgumentException si el pedido no existe o los minutos son negativos
     * @throws IllegalStateException si el pedido no está pendiente
     * @throws UncheckedIOException si no se pudo guardar (el pedido sigue pendiente)
     */
    public synchronized Pedido marcarEntregado(String idPedido, long minutosTraslado) {
        if (minutosTraslado < 0) {
            throw new IllegalArgumentException("Los minutos de traslado no pueden ser negativos");
        }
        Pedido pedido = exigirPedido(idPedido);
        pedido.entregar(LocalDateTime.now(reloj).withNano(0), minutosTraslado);
        pendientes.eliminar(pedido.id());
        try {
            guardar();
        } catch (UncheckedIOException error) {
            pedido.restaurar(EstadoPedido.PENDIENTE, pedido.motivo(), pedido.confirmado(), null, -1);
            pendientes.insertar(pedido.id(), pedido);
            throw error;
        }
        return pedido.copia();
    }

    /** Destinos de los pedidos pendientes, sin repetir, en el orden del primer pedido de cada uno. */
    public synchronized String[] destinosPendientes() {
        Pedido[] lista = pendientes.enOrden(new Pedido[pendientes.tamano()]);
        String[] destinos = new String[lista.length];
        int cantidad = 0;
        for (Pedido pedido : lista) {
            if (Pedido.posicion(destinos, cantidad, pedido.destino()) < 0) {
                destinos[cantidad++] = pedido.destino();
            }
        }
        String[] resultado = new String[cantidad];
        System.arraycopy(destinos, 0, resultado, 0, cantidad);
        return resultado;
    }

    /** Pedidos pendientes hacia un destino: los que se entregan juntos en una misma parada. */
    public synchronized Pedido[] pendientesHacia(String destino) {
        Pedido[] lista = pendientes.enOrden(new Pedido[pendientes.tamano()]);
        return filtrar(lista, null, destino == null ? "" : destino.strip());
    }

    // ---- consultas (persona 5) ----

    /** Todos los pedidos de la sede, en cualquier estado, en el orden en que se registraron. */
    public synchronized Pedido[] historial() {
        return filtrar(historial.enOrden(new Pedido[historial.tamano()]), null, null);
    }

    /** Pedidos aceptados que todavía no se entregan, en el orden en que se registraron. */
    public synchronized Pedido[] pendientes() {
        return filtrar(pendientes.enOrden(new Pedido[pendientes.tamano()]), null, null);
    }

    /** Pedidos entregados: el historial de ventas de la sede. */
    public synchronized Pedido[] entregados() {
        return filtrar(historial.enOrden(new Pedido[historial.tamano()]), EstadoPedido.ENTREGADO, null);
    }

    /** Copia del pedido con ese id, o null si no existe. */
    public synchronized Pedido buscar(String idPedido) {
        if (idPedido == null || idPedido.isBlank()) {
            return null;
        }
        Pedido pedido = historial.buscar(idPedido.strip());
        return pedido == null ? null : pedido.copia();
    }

    /** Copias de los pedidos con ese estado y destino (null = cualquiera). */
    private static Pedido[] filtrar(Pedido[] lista, EstadoPedido estado, String destino) {
        Pedido[] elegidos = new Pedido[lista.length];
        int cantidad = 0;
        for (Pedido pedido : lista) {
            if ((estado == null || pedido.estado() == estado) && (destino == null || pedido.destino().equals(destino))) {
                elegidos[cantidad++] = pedido.copia();
            }
        }
        Pedido[] resultado = new Pedido[cantidad];
        System.arraycopy(elegidos, 0, resultado, 0, cantidad);
        return resultado;
    }

    // ---- apoyo ----

    private Pedido exigirPedido(String idPedido) {
        if (idPedido == null || idPedido.isBlank()) {
            throw new IllegalArgumentException("El identificador del pedido es obligatorio");
        }
        Pedido pedido = historial.buscar(idPedido.strip());
        if (pedido == null) {
            throw new IllegalArgumentException("Pedido inexistente: " + idPedido.strip());
        }
        return pedido;
    }

    private String nuevoId() {
        String numero = Integer.toString(siguienteNumero++);
        StringBuilder id = new StringBuilder(sedeLocal).append('-');
        for (int i = numero.length(); i < DIGITOS_ID; i++) {
            id.append('0');
        }
        return id.append(numero).toString();
    }

    /** Agrega un pedido leído del archivo y ajusta el contador de ids. */
    private void cargar(Pedido pedido) {
        if (historial.contiene(pedido.id())) {
            throw new IllegalArgumentException("Pedido repetido: " + pedido.id());
        }
        historial.insertar(pedido.id(), pedido);
        if (pedido.estado() == EstadoPedido.PENDIENTE) {
            pendientes.insertar(pedido.id(), pedido);
        }
        String prefijo = sedeLocal + "-";
        if (pedido.id().startsWith(prefijo)) {
            try {
                siguienteNumero = Math.max(siguienteNumero,
                        Integer.parseInt(pedido.id().substring(prefijo.length())) + 1);
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Identificador de pedido inválido: " + pedido.id(), error);
            }
        }
    }

    private void guardar() {
        if (persistencia == null) {
            return;
        }
        try {
            persistencia.guardar(historial.enOrden(new Pedido[historial.tamano()]));
        } catch (IOException error) {
            throw new UncheckedIOException("No se pudo guardar pedidos.json", error);
        }
    }

    /**
     * Guarda sin interrumpir el flujo: se usa después de reservar, liberar o confirmar en otras sedes,
     * cuando esos cambios ya no se pueden deshacer. Si falla, el archivo queda en un estado anterior
     * que {@link #recuperarPedidosInterrumpidos()} sabe terminar.
     */
    private void guardarSinFallar() {
        try {
            guardar();
        } catch (UncheckedIOException error) {
            LOG.log(Level.SEVERE, "No se pudo guardar pedidos.json; se recuperará al reiniciar", error);
        }
    }

    private static int unidades(LineaPedido[] lineas) {
        int total = 0;
        for (LineaPedido linea : lineas) {
            total += linea.cantidad();
        }
        return total;
    }

    private static String colones(long monto) {
        return "₡" + String.format("%,d", monto);
    }
}

package convitec.inventario;

/**
 * Catálogo e inventario de una sede. El catálogo es un {@link ArbolAVL} indexado por
 * código; cada nodo guarda el producto y sus cantidades en todas las sedes, de modo que
 * una sola búsqueda O(log n) responde tanto la consulta local como la global.
 *
 * <p>Los métodos públicos son {@code synchronized}: la sede recibe llamadas de la interfaz
 * web y de los mensajes de otras sedes al mismo tiempo.
 */
public final class Inventario {

    /** Nodo del catálogo. En la posición de la sede local van sus existencias físicas. */
    private static final class Entrada {
        private final Producto producto;
        private final int[] cantidades;
        private int reservado;

        private Entrada(Producto producto, int cantidadSedes) {
            this.producto = producto;
            this.cantidades = new int[cantidadSedes];
        }
    }

    /** Unidades apartadas para un pedido; los códigos no se repiten. */
    private static final class Reserva {
        private final String idPedido;
        private final String[] codigos;
        private final int[] cantidades;

        private Reserva(String idPedido, String[] codigos, int[] cantidades) {
            this.idPedido = idPedido;
            this.codigos = codigos;
            this.cantidades = cantidades;
        }

        private boolean mismoContenido(Reserva otra) {
            if (codigos.length != otra.codigos.length) {
                return false;
            }
            for (int i = 0; i < codigos.length; i++) {
                int j = buscarCodigo(otra.codigos, otra.codigos.length, codigos[i]);
                if (j < 0 || otra.cantidades[j] != cantidades[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    private final String[] sedes;
    private final int local;
    private final ArbolAVL<Entrada> catalogo = new ArbolAVL<>();
    private final ArbolAVL<Reserva> reservas = new ArbolAVL<>();

    /**
     * @param sedes códigos de todas las sedes (pueden cambiar en la defensa)
     * @param sedeLocal código de la sede que ejecuta esta instancia
     */
    public Inventario(String[] sedes, String sedeLocal) {
        if (sedes == null || sedes.length == 0) {
            throw new IllegalArgumentException("Debe indicar al menos una sede");
        }
        this.sedes = new String[sedes.length];
        for (int i = 0; i < sedes.length; i++) {
            if (sedes[i] == null || sedes[i].isBlank()) {
                throw new IllegalArgumentException("Código de sede vacío");
            }
            this.sedes[i] = sedes[i].strip();
            for (int j = 0; j < i; j++) {
                if (this.sedes[j].equals(this.sedes[i])) {
                    throw new IllegalArgumentException("Sede duplicada: " + this.sedes[i]);
                }
            }
        }
        this.local = indiceSede(sedeLocal);
    }

    public synchronized String sedeLocal() {
        return sedes[local];
    }

    public synchronized String[] sedes() {
        return sedes.clone();
    }

    /** Registra un producto nuevo en el catálogo con existencias en cero. */
    public synchronized void agregarProducto(Producto producto) {
        if (producto == null) {
            throw new IllegalArgumentException("El producto no puede ser nulo");
        }
        if (catalogo.contiene(producto.codigo())) {
            throw new IllegalArgumentException("Ya existe el producto " + producto.codigo());
        }
        catalogo.insertar(producto.codigo(), new Entrada(producto, sedes.length));
    }

    /** Devuelve el producto con ese código, o null si no existe. */
    public synchronized Producto buscarProducto(String codigo) {
        Entrada entrada = catalogo.buscar(exigirCodigo(codigo));
        return entrada == null ? null : entrada.producto;
    }

    public synchronized int cantidadProductos() {
        return catalogo.tamano();
    }

    /** Incorpora unidades nuevas al inventario local. */
    public synchronized void entradaExistencias(String codigo, int cantidad) {
        Entrada entrada = exigirEntrada(codigo);
        exigirPositiva(cantidad);
        if (entrada.cantidades[local] > Integer.MAX_VALUE - cantidad) {
            throw new IllegalArgumentException("La cantidad excede el máximo permitido para " + codigo);
        }
        entrada.cantidades[local] += cantidad;
    }

    /** Descuenta unidades vendidas. No puede tocar unidades reservadas por pedidos. */
    public synchronized void descontarExistencias(String codigo, int cantidad) {
        Entrada entrada = exigirEntrada(codigo);
        exigirPositiva(cantidad);
        if (disponible(entrada) < cantidad) {
            throw new IllegalStateException("Existencias insuficientes de " + codigo
                    + ": disponibles " + disponible(entrada) + ", solicitadas " + cantidad);
        }
        entrada.cantidades[local] -= cantidad;
    }

    /** Unidades locales que se pueden vender o reservar. */
    public synchronized int disponibleLocal(String codigo) {
        return disponible(exigirEntrada(codigo));
    }

    /** Inventario local completo, ordenado por código. */
    public synchronized ExistenciaLocal[] consultarLocal() {
        Entrada[] entradas = catalogo.enOrden(new Entrada[catalogo.tamano()]);
        ExistenciaLocal[] resultado = new ExistenciaLocal[entradas.length];
        for (int i = 0; i < entradas.length; i++) {
            Entrada entrada = entradas[i];
            resultado[i] = new ExistenciaLocal(entrada.producto, entrada.cantidades[local],
                    entrada.reservado, disponible(entrada));
        }
        return resultado;
    }

    /**
     * Aparta unidades locales para un pedido, todo o nada: si alguna línea no tiene
     * disponibilidad no se reserva nada y devuelve false. Las líneas con el mismo código
     * se suman. Repetir la misma reserva (mensaje duplicado) no tiene efecto.
     */
    public synchronized boolean reservar(String idPedido, String[] codigos, int[] cantidades) {
        Reserva reserva = normalizar(exigirPedido(idPedido), codigos, cantidades);
        Reserva existente = reservas.buscar(reserva.idPedido);
        if (existente != null) {
            if (!existente.mismoContenido(reserva)) {
                throw new IllegalStateException("El pedido " + idPedido + " ya tiene otra reserva");
            }
            return true;
        }
        Entrada[] entradas = new Entrada[reserva.codigos.length];
        for (int i = 0; i < entradas.length; i++) {
            entradas[i] = exigirEntrada(reserva.codigos[i]);
            if (disponible(entradas[i]) < reserva.cantidades[i]) {
                return false;
            }
        }
        for (int i = 0; i < entradas.length; i++) {
            entradas[i].reservado += reserva.cantidades[i];
        }
        reservas.insertar(reserva.idPedido, reserva);
        return true;
    }

    /** Convierte la reserva en venta: descuenta las existencias. False si no existe. */
    public synchronized boolean confirmarReserva(String idPedido) {
        Reserva reserva = reservas.eliminar(exigirPedido(idPedido));
        if (reserva == null) {
            return false;
        }
        for (int i = 0; i < reserva.codigos.length; i++) {
            Entrada entrada = catalogo.buscar(reserva.codigos[i]);
            entrada.reservado -= reserva.cantidades[i];
            entrada.cantidades[local] -= reserva.cantidades[i];
        }
        return true;
    }

    /** Devuelve las unidades apartadas al inventario disponible. False si no existe. */
    public synchronized boolean liberarReserva(String idPedido) {
        Reserva reserva = reservas.eliminar(exigirPedido(idPedido));
        if (reserva == null) {
            return false;
        }
        for (int i = 0; i < reserva.codigos.length; i++) {
            catalogo.buscar(reserva.codigos[i]).reservado -= reserva.cantidades[i];
        }
        return true;
    }

    public synchronized boolean tieneReserva(String idPedido) {
        return reservas.contiene(exigirPedido(idPedido));
    }

    /** Valida las líneas y suma los códigos repetidos. O(k²) con k líneas por pedido (k pequeño). */
    private static Reserva normalizar(String idPedido, String[] codigos, int[] cantidades) {
        if (codigos == null || cantidades == null || codigos.length == 0
                || codigos.length != cantidades.length) {
            throw new IllegalArgumentException("Las líneas del pedido " + idPedido + " son inválidas");
        }
        String[] unicos = new String[codigos.length];
        int[] sumas = new int[codigos.length];
        int cantidadUnicos = 0;
        for (int i = 0; i < codigos.length; i++) {
            String codigo = exigirCodigo(codigos[i]);
            exigirPositiva(cantidades[i]);
            int j = buscarCodigo(unicos, cantidadUnicos, codigo);
            if (j < 0) {
                unicos[cantidadUnicos] = codigo;
                sumas[cantidadUnicos++] = cantidades[i];
            } else if (sumas[j] > Integer.MAX_VALUE - cantidades[i]) {
                throw new IllegalArgumentException("La cantidad excede el máximo permitido para " + codigo);
            } else {
                sumas[j] += cantidades[i];
            }
        }
        String[] codigosFinales = new String[cantidadUnicos];
        int[] cantidadesFinales = new int[cantidadUnicos];
        System.arraycopy(unicos, 0, codigosFinales, 0, cantidadUnicos);
        System.arraycopy(sumas, 0, cantidadesFinales, 0, cantidadUnicos);
        return new Reserva(idPedido, codigosFinales, cantidadesFinales);
    }

    private static int buscarCodigo(String[] codigos, int cantidad, String codigo) {
        for (int i = 0; i < cantidad; i++) {
            if (codigos[i].equals(codigo)) {
                return i;
            }
        }
        return -1;
    }

    private static String exigirPedido(String idPedido) {
        if (idPedido == null || idPedido.isBlank()) {
            throw new IllegalArgumentException("El identificador del pedido es obligatorio");
        }
        return idPedido.strip();
    }

    private int disponible(Entrada entrada) {
        return entrada.cantidades[local] - entrada.reservado;
    }

    private Entrada exigirEntrada(String codigo) {
        Entrada entrada = catalogo.buscar(exigirCodigo(codigo));
        if (entrada == null) {
            throw new IllegalArgumentException("Producto inexistente: " + codigo);
        }
        return entrada;
    }

    private int indiceSede(String sede) {
        if (sede != null) {
            for (int i = 0; i < sedes.length; i++) {
                if (sedes[i].equals(sede.strip())) {
                    return i;
                }
            }
        }
        throw new IllegalArgumentException("Sede desconocida: " + sede);
    }

    private static String exigirCodigo(String codigo) {
        if (codigo == null || codigo.isBlank()) {
            throw new IllegalArgumentException("El código del producto es obligatorio");
        }
        return codigo.strip();
    }

    private static void exigirPositiva(int cantidad) {
        if (cantidad <= 0) {
            throw new IllegalArgumentException("La cantidad debe ser positiva");
        }
    }
}

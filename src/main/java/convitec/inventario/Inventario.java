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

    private final String[] sedes;
    private final int local;
    private final ArbolAVL<Entrada> catalogo = new ArbolAVL<>();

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

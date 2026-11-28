package convitec.inventario;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Path;

/**
 * Catálogo e inventario de una sede. El catálogo es un {@link ArbolAVL} indexado por
 * código; cada nodo guarda el producto y sus cantidades en todas las sedes, de modo que
 * una sola búsqueda O(log n) responde tanto la consulta local como la global.
 *
 * <p>Con carpeta de datos, cada cambio se guarda de inmediato; si el guardado falla, el
 * cambio se revierte en memoria y se lanza {@link UncheckedIOException}, así memoria y
 * disco nunca divergen. Al iniciar se reconstruyen el AVL y las reservas desde los archivos.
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
    private PersistenciaInventario persistencia;
    private CambioInventario oyente;

    /**
     * Inventario persistente: carga lo guardado en {@code carpetaDatos} (si existe) y
     * guarda ahí cada cambio posterior.
     *
     * @throws IllegalStateException si los archivos son inconsistentes
     */
    public Inventario(String[] sedes, String sedeLocal, Path carpetaDatos) throws IOException {
        this(sedes, sedeLocal);
        PersistenciaInventario archivos = new PersistenciaInventario(carpetaDatos);
        try {
            for (Producto producto : archivos.cargarProductos()) {
                agregarProducto(producto);
            }
            restaurar(archivos.cargarEstado());
        } catch (IllegalArgumentException | IllegalStateException error) {
            throw new IllegalStateException("Datos locales inconsistentes en " + carpetaDatos.getFileName()
                    + ": " + error.getMessage(), error);
        }
        persistencia = archivos;
    }

    /**
     * Inventario solo en memoria (pruebas).
     *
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
        Entrada entrada = new Entrada(producto, sedes.length);
        catalogo.insertar(producto.codigo(), entrada);
        guardarProductos(() -> catalogo.eliminar(producto.codigo()));
        notificar(entrada);
    }

    /**
     * Agrega los productos de un archivo semilla que aún no estén en el catálogo.
     *
     * @return cantidad de productos agregados
     */
    public synchronized int importarProductos(Path archivo) throws IOException {
        Producto[] nuevos = PersistenciaInventario.leerProductos(archivo);
        String[] agregados = new String[nuevos.length];
        int cantidad = 0;
        for (Producto producto : nuevos) {
            if (!catalogo.contiene(producto.codigo())) {
                catalogo.insertar(producto.codigo(), new Entrada(producto, sedes.length));
                agregados[cantidad++] = producto.codigo();
            }
        }
        int total = cantidad;
        if (total > 0) {
            guardarProductos(() -> {
                for (int i = 0; i < total; i++) {
                    catalogo.eliminar(agregados[i]);
                }
            });
        }
        for (int i = 0; i < total; i++) {
            notificar(catalogo.buscar(agregados[i]));
        }
        return total;
    }

    /** Registra quién publica los cambios locales (mensajería). Null para desactivarlo. */
    public synchronized void setOyente(CambioInventario oyente) {
        this.oyente = oyente;
    }

    /** Publica la disponibilidad de todo el catálogo, p. ej. al iniciar o cuando se une una sede. */
    public synchronized void publicarInventarioLocal() {
        for (Entrada entrada : catalogo.enOrden(new Entrada[catalogo.tamano()])) {
            notificar(entrada);
        }
    }

    /**
     * Aplica la sincronización recibida de otra sede. Si el producto no estaba en el
     * catálogo, lo agrega. Los mensajes de la propia sede se ignoran.
     */
    public synchronized void aplicarCambioRemoto(String sede, Producto producto, int disponible) {
        int indice = indiceSede(sede);
        if (producto == null) {
            throw new IllegalArgumentException("El producto no puede ser nulo");
        }
        if (disponible < 0) {
            throw new IllegalArgumentException("La disponibilidad no puede ser negativa");
        }
        if (indice == local) {
            return;
        }
        Entrada entrada = catalogo.buscar(producto.codigo());
        if (entrada == null) {
            entrada = new Entrada(producto, sedes.length);
            catalogo.insertar(producto.codigo(), entrada);
            guardarProductos(() -> catalogo.eliminar(producto.codigo()));
        }
        Entrada destino = entrada;
        int anterior = destino.cantidades[indice];
        destino.cantidades[indice] = disponible;
        guardarEstado(() -> destino.cantidades[indice] = anterior);
    }

    /** Disponibilidad de un producto en todas las sedes, o null si no existe. O(log n). */
    public synchronized DisponibilidadGlobal disponibilidadGlobal(String codigo) {
        Entrada entrada = catalogo.buscar(exigirCodigo(codigo));
        return entrada == null ? null : global(entrada);
    }

    /** Catálogo global de ConviTEC con la disponibilidad por sede, ordenado por código. */
    public synchronized DisponibilidadGlobal[] consultarGlobal() {
        Entrada[] entradas = catalogo.enOrden(new Entrada[catalogo.tamano()]);
        DisponibilidadGlobal[] resultado = new DisponibilidadGlobal[entradas.length];
        for (int i = 0; i < entradas.length; i++) {
            resultado[i] = global(entradas[i]);
        }
        return resultado;
    }

    private DisponibilidadGlobal global(Entrada entrada) {
        int[] porSede = entrada.cantidades.clone();
        porSede[local] = disponible(entrada);
        return new DisponibilidadGlobal(entrada.producto, sedes, porSede);
    }

    private void notificar(Entrada entrada) {
        if (oyente != null) {
            oyente.disponibleCambio(sedes[local], entrada.producto, disponible(entrada));
        }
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
        guardarEstado(() -> entrada.cantidades[local] -= cantidad);
        notificar(entrada);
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
        guardarEstado(() -> entrada.cantidades[local] += cantidad);
        notificar(entrada);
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
        aplicarReserva(reserva, 1);
        reservas.insertar(reserva.idPedido, reserva);
        guardarEstado(() -> {
            reservas.eliminar(reserva.idPedido);
            aplicarReserva(reserva, -1);
        });
        notificar(reserva);
        return true;
    }

    /** Convierte la reserva en venta: descuenta las existencias. False si no existe. */
    public synchronized boolean confirmarReserva(String idPedido) {
        Reserva reserva = reservas.eliminar(exigirPedido(idPedido));
        if (reserva == null) {
            return false;
        }
        aplicarReserva(reserva, -1);
        descontarReservadas(reserva, 1);
        guardarEstado(() -> {
            descontarReservadas(reserva, -1);
            aplicarReserva(reserva, 1);
            reservas.insertar(reserva.idPedido, reserva);
        });
        return true;
    }

    /** Devuelve las unidades apartadas al inventario disponible. False si no existe. */
    public synchronized boolean liberarReserva(String idPedido) {
        Reserva reserva = reservas.eliminar(exigirPedido(idPedido));
        if (reserva == null) {
            return false;
        }
        aplicarReserva(reserva, -1);
        guardarEstado(() -> {
            aplicarReserva(reserva, 1);
            reservas.insertar(reserva.idPedido, reserva);
        });
        notificar(reserva);
        return true;
    }

    private void notificar(Reserva reserva) {
        for (String codigo : reserva.codigos) {
            notificar(catalogo.buscar(codigo));
        }
    }

    /** signo = 1 aparta las unidades de la reserva, -1 las devuelve. */
    private void aplicarReserva(Reserva reserva, int signo) {
        for (int i = 0; i < reserva.codigos.length; i++) {
            catalogo.buscar(reserva.codigos[i]).reservado += signo * reserva.cantidades[i];
        }
    }

    /** signo = 1 descuenta de las existencias locales, -1 las repone. */
    private void descontarReservadas(Reserva reserva, int signo) {
        for (int i = 0; i < reserva.codigos.length; i++) {
            catalogo.buscar(reserva.codigos[i]).cantidades[local] -= signo * reserva.cantidades[i];
        }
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

    /** Reconstruye existencias y reservas desde el archivo. Se llama antes de activar el guardado. */
    private void restaurar(PersistenciaInventario.Estado estado) {
        for (PersistenciaInventario.FilaExistencia fila : estado.existencias()) {
            Entrada entrada = catalogo.buscar(fila.codigo());
            if (entrada == null) {
                throw new IllegalStateException("Existencias de un producto inexistente: " + fila.codigo());
            }
            if (fila.cantidad() < 0) {
                throw new IllegalStateException("Existencias negativas de " + fila.codigo());
            }
            int sede = buscarSede(fila.sede());
            if (sede >= 0) { // una sede retirada de la configuración se ignora
                entrada.cantidades[sede] = fila.cantidad();
            }
        }
        PersistenciaInventario.FilaReserva[] filas = estado.reservas();
        int inicio = 0;
        while (inicio < filas.length) {
            int fin = inicio;
            while (fin < filas.length && filas[fin].pedido().equals(filas[inicio].pedido())) {
                fin++;
            }
            String[] codigos = new String[fin - inicio];
            int[] cantidades = new int[fin - inicio];
            for (int i = inicio; i < fin; i++) {
                codigos[i - inicio] = filas[i].codigo();
                cantidades[i - inicio] = filas[i].cantidad();
            }
            if (!reservar(filas[inicio].pedido(), codigos, cantidades)) {
                throw new IllegalStateException("La reserva " + filas[inicio].pedido()
                        + " excede las existencias guardadas");
            }
            inicio = fin;
        }
    }

    private void guardarProductos(Runnable revertir) {
        if (persistencia == null) {
            return;
        }
        Entrada[] entradas = catalogo.enOrden(new Entrada[catalogo.tamano()]);
        Producto[] productos = new Producto[entradas.length];
        for (int i = 0; i < entradas.length; i++) {
            productos[i] = entradas[i].producto;
        }
        try {
            persistencia.guardarProductos(productos);
        } catch (IOException error) {
            revertir.run();
            throw new UncheckedIOException("No se pudo guardar el catálogo; el cambio se revirtió", error);
        }
    }

    private void guardarEstado(Runnable revertir) {
        if (persistencia == null) {
            return;
        }
        Entrada[] entradas = catalogo.enOrden(new Entrada[catalogo.tamano()]);
        int cantidadFilas = 0;
        for (Entrada entrada : entradas) {
            for (int cantidad : entrada.cantidades) {
                if (cantidad != 0) {
                    cantidadFilas++;
                }
            }
        }
        PersistenciaInventario.FilaExistencia[] existencias = new PersistenciaInventario.FilaExistencia[cantidadFilas];
        int fila = 0;
        for (Entrada entrada : entradas) {
            for (int sede = 0; sede < sedes.length; sede++) {
                if (entrada.cantidades[sede] != 0) {
                    existencias[fila++] = new PersistenciaInventario.FilaExistencia(
                            entrada.producto.codigo(), sedes[sede], entrada.cantidades[sede]);
                }
            }
        }
        Reserva[] activas = reservas.enOrden(new Reserva[reservas.tamano()]);
        int cantidadLineas = 0;
        for (Reserva reserva : activas) {
            cantidadLineas += reserva.codigos.length;
        }
        PersistenciaInventario.FilaReserva[] lineas = new PersistenciaInventario.FilaReserva[cantidadLineas];
        fila = 0;
        for (Reserva reserva : activas) {
            for (int i = 0; i < reserva.codigos.length; i++) {
                lineas[fila++] = new PersistenciaInventario.FilaReserva(
                        reserva.idPedido, reserva.codigos[i], reserva.cantidades[i]);
            }
        }
        try {
            persistencia.guardarEstado(existencias, lineas);
        } catch (IOException error) {
            revertir.run();
            throw new UncheckedIOException("No se pudo guardar el inventario; el cambio se revirtió", error);
        }
    }

    private int buscarSede(String sede) {
        for (int i = 0; i < sedes.length; i++) {
            if (sedes[i].equals(sede)) {
                return i;
            }
        }
        return -1;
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
        int indice = sede == null ? -1 : buscarSede(sede.strip());
        if (indice < 0) {
            throw new IllegalArgumentException("Sede desconocida: " + sede);
        }
        return indice;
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

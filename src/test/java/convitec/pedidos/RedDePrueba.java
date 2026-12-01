package convitec.pedidos;

import convitec.inventario.ExistenciaLocal;
import convitec.inventario.Inventario;
import convitec.inventario.Producto;
import convitec.mensajeria.RedMemoria;
import convitec.mensajeria.ServicioMensajeria;
import java.io.IOException;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

/**
 * Cuatro sedes conectadas por una {@link RedMemoria} (sin RabbitMQ), con el mismo catálogo y un
 * validador de rutas que imita el grafo del enunciado: Liberia y Cañas forman un componente aislado.
 */
final class RedDePrueba {

    static final String[] SEDES = {"LIB", "ALA", "SJO", "LIM"};
    static final Producto AGUA = new Producto("P001", "Agua", "Agua purificada", "Bebidas", 700);
    static final Producto GALLETAS = new Producto("P002", "Galletas", "Galletas de vainilla", "Snacks", 1200);
    static final Producto CAFE = new Producto("P003", "Café", "Café molido", "Bebidas", 4200);
    static final LocalDateTime AHORA = LocalDateTime.of(2026, 12, 1, 11, 0);
    static final Clock RELOJ = Clock.fixed(AHORA.toInstant(ZoneOffset.UTC), ZoneOffset.UTC);

    /** Componente de Guanacaste en el grafo del enunciado. */
    private static final String[] GUANACASTE = {"Liberia", "Cañas"};
    private static final String[] RESTO = {"Alajuela", "San José", "Limón", "Heredia", "Cartago", "Puntarenas",
        "Orotina", "Paraíso", "Turrialba", "Guápiles", "Siquirres"};

    /** Nombre del vértice de cada sede en el grafo. */
    static String ubicacion(String sede) {
        return switch (sede) {
            case "LIB" -> "Liberia";
            case "ALA" -> "Alajuela";
            case "SJO" -> "San José";
            case "LIM" -> "Limón";
            default -> throw new IllegalArgumentException("Sede desconocida: " + sede);
        };
    }

    /** Validador falso con la conectividad del enunciado. */
    static final ValidadorRuta GRAFO_ENUNCIADO = (sede, destino) -> {
        boolean origenAislado = contiene(GUANACASTE, ubicacion(sede));
        if (contiene(GUANACASTE, destino)) {
            return origenAislado;
        }
        if (contiene(RESTO, destino)) {
            return !origenAislado;
        }
        throw new IllegalArgumentException("Ubicación desconocida: " + destino);
    };

    final RedMemoria red = new RedMemoria(SEDES);

    /** Una sede: inventario en memoria, mensajería sobre la red y su gestor de pedidos. */
    final class Sede {
        final Inventario inventario;
        final ServicioMensajeria mensajeria;
        GestorPedidos pedidos;

        Sede(String codigo, long timeoutMs) throws IOException {
            inventario = new Inventario(SEDES, codigo);
            inventario.agregarProducto(AGUA);
            inventario.agregarProducto(GALLETAS);
            inventario.agregarProducto(CAFE);
            mensajeria = new ServicioMensajeria(inventario, red.crear(codigo), timeoutMs);
            mensajeria.iniciar();
            pedidos = new GestorPedidos(inventario, mensajeria, GRAFO_ENUNCIADO, null, RELOJ);
        }

        /** Disponible local: existencias menos lo reservado. */
        int disponible(String codigo) {
            return inventario.disponibleLocal(codigo);
        }

        /** Existencias físicas locales (incluye lo reservado). */
        int existencias(String codigo) {
            return local(codigo).existencias();
        }

        int reservado(String codigo) {
            return local(codigo).reservado();
        }

        private ExistenciaLocal local(String codigo) {
            for (ExistenciaLocal fila : inventario.consultarLocal()) {
                if (fila.producto().codigo().equals(codigo)) {
                    return fila;
                }
            }
            throw new IllegalArgumentException("Producto inexistente: " + codigo);
        }
    }

    Sede sede(String codigo) throws IOException {
        return new Sede(codigo, 1000);
    }

    private static boolean contiene(String[] lista, String valor) {
        for (String elemento : lista) {
            if (elemento.equals(valor)) {
                return true;
            }
        }
        return false;
    }
}

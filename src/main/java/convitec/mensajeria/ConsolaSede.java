package convitec.mensajeria;

import convitec.inventario.DisponibilidadGlobal;
import convitec.inventario.ExistenciaLocal;
import convitec.inventario.Inventario;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import convitec.pedidos.GestorPedidos;
import convitec.pedidos.ResultadoPedido;
import convitec.distribucion.GrafoDistribucion;

/**
 * Consola de texto de una sede, para probar la mensajería (también entre computadoras) sin la
 * interfaz web. Comandos: global, local, entrada, reservar, confirmar, liberar, ayuda, salir.
 */
public final class ConsolaSede {

    private final Inventario inventario;
    private final ServicioMensajeria servicio;
    private final GestorPedidos pedidos;
    private final GrafoDistribucion grafo;
    private final BufferedReader entrada;
    private final PrintStream salida;

    public ConsolaSede(Inventario inventario, ServicioMensajeria servicio,
            BufferedReader entrada, PrintStream salida) {
        this(inventario, servicio, entrada, salida, null);
    }
        public ConsolaSede(Inventario inventario, ServicioMensajeria servicio,
            BufferedReader entrada, PrintStream salida, GestorPedidos pedidos) {
        this(inventario, servicio, entrada, salida, pedidos, null);
    }

    public ConsolaSede(Inventario inventario, ServicioMensajeria servicio,
            BufferedReader entrada, PrintStream salida, GestorPedidos pedidos,
            GrafoDistribucion grafo) {
        this.inventario = inventario;
        this.servicio = servicio;
        this.entrada = entrada;
        this.salida = salida;
        this.pedidos = pedidos;
        this.grafo = grafo;
    }

    /** Lee y ejecuta comandos hasta "salir" o el fin de la entrada. */
    public void ejecutar() throws IOException {
        salida.println("Sede " + inventario.sedeLocal() + " lista. Escribí 'ayuda' para ver los comandos.");
        String linea;
        while ((linea = entrada.readLine()) != null) {
            linea = linea.strip();
            if (linea.isEmpty()) {
                continue;
            }
            if (linea.equals("salir")) {
                return;
            }
            try {
                procesar(linea.split("\\s+"));
            } catch (RuntimeException e) {
                salida.println("Error: " + e.getMessage());
            }
        }
    }

    private void procesar(String[] p) {
        switch (p[0]) {
            case "ayuda" -> ayuda();
            case "global" -> mostrarGlobal();
            case "local" -> mostrarLocal();
            case "entrada" -> {
                exigir(p, 3, "entrada <codigo> <cantidad>");
                inventario.entradaExistencias(p[1], entero(p[2]));
                salida.println("Entrada registrada. Disponible local de " + p[1] + ": " + inventario.disponibleLocal(p[1]));
            }
            case "reservar" -> {
                exigir(p, 4, "reservar <sede> <pedido> <codigo:cantidad[,codigo:cantidad...]>");
                reservar(p[1], p[2], p[3]);
            }
            case "confirmar" -> {
                exigir(p, 3, "confirmar <sede> <pedido>");
                salida.println(servicio.confirmarEn(p[1], p[2]) ? "Confirmación enviada/aplicada." : "No se pudo confirmar.");
            }
            case "liberar" -> {
                exigir(p, 3, "liberar <sede> <pedido>");
                salida.println(servicio.liberarEn(p[1], p[2]) ? "Liberación enviada/aplicada." : "No se pudo liberar.");
            }
            case "pedido" -> {
                if (pedidos == null) {
                    throw new IllegalStateException("La gestión de pedidos no está disponible");
                }
                if (p.length < 4) {
                    throw new IllegalArgumentException("Uso: pedido <codigo> <cantidad> <destino>");
                }
                String destino = String.join(" ", java.util.Arrays.copyOfRange(p, 3, p.length));
                ResultadoPedido resultado = pedidos.registrarPedido(
                        destino, new String[]{p[1]}, new int[]{entero(p[2])});
                salida.println(resultado.mensaje());
            }
            case "entregar" -> {
                exigir(p, 1, "entregar");
                entregarPendientes();
            }
            default -> salida.println("Comando desconocido: " + p[0] + ". Escribí 'ayuda'.");
        }
    }

    private void reservar(String sede, String pedido, String lineas) {
        String[] items = lineas.split(",", -1);
        String[] codigos = new String[items.length];
        int[] cantidades = new int[items.length];
        for (int i = 0; i < items.length; i++) {
            int separador = items[i].indexOf(':');
            if (separador <= 0) {
                throw new IllegalArgumentException("Formato inválido '" + items[i] + "', se espera codigo:cantidad");
            }
            codigos[i] = items[i].substring(0, separador);
            cantidades[i] = entero(items[i].substring(separador + 1));
        }
        boolean reservado = servicio.reservarEn(sede, pedido, codigos, cantidades);
        salida.println(reservado ? "Reservado en " + sede + "." : "No se pudo reservar en " + sede + " (sin disponibilidad o sin respuesta).");
    }

    private void mostrarGlobal() {
        DisponibilidadGlobal[] filas = inventario.consultarGlobal();
        if (filas.length == 0) {
            salida.println("El catálogo está vacío.");
            return;
        }
        for (DisponibilidadGlobal fila : filas) {
            StringBuilder texto = new StringBuilder(fila.producto().codigo()).append("  ")
                    .append(fila.producto().nombre()).append("  |");
            String[] sedes = fila.sedes();
            int[] cantidades = fila.porSede();
            for (int i = 0; i < sedes.length; i++) {
                texto.append(' ').append(sedes[i]).append('=').append(cantidades[i]);
            }
            salida.println(texto);
        }
    }

    private void mostrarLocal() {
        ExistenciaLocal[] filas = inventario.consultarLocal();
        if (filas.length == 0) {
            salida.println("El inventario local está vacío.");
            return;
        }
        for (ExistenciaLocal fila : filas) {
            salida.println(fila.producto().codigo() + "  " + fila.producto().nombre() + "  existencias="
                    + fila.existencias() + " reservado=" + fila.reservado() + " disponible=" + fila.disponible());
        }
    }

        private void entregarPendientes() {
        if (pedidos == null || grafo == null) {
            throw new IllegalStateException("La distribución no está disponible");
        }

        String[] destinos = pedidos.destinosPendientes();
        if (destinos.length == 0) {
            salida.println("No hay pedidos pendientes.");
            return;
        }

        GrafoDistribucion.Recorrido recorrido = grafo.planificar(inventario.sedeLocal(), destinos);
        long minutosAcumulados = 0;

        for (GrafoDistribucion.Camino tramo : recorrido.tramos()) {
            minutosAcumulados += tramo.minutos();
            String[] ubicaciones = tramo.ubicaciones();
            String parada = ubicaciones[ubicaciones.length - 1];

            for (var pedido : pedidos.pendientesHacia(parada)) {
                pedidos.marcarEntregado(pedido.id(), minutosAcumulados);
                salida.println("Pedido " + pedido.id() + " entregado en " + parada
                        + " (" + minutosAcumulados + " min).");
            }
        }

        for (String destino : recorrido.destinosInalcanzables()) {
            salida.println("Quedan pedidos pendientes para " + destino + ": destino inalcanzable.");
        }
    }

    private void ayuda() {
        salida.println("Comandos:");
        salida.println("  global                                   disponibilidad en todas las sedes");
        salida.println("  local                                    inventario de esta sede");
        salida.println("  entrada <codigo> <cantidad>              suma existencias locales");
        salida.println("  reservar <sede> <pedido> <cod:cant,...>  aparta unidades en una sede");
        salida.println("  confirmar <sede> <pedido>                convierte la reserva en venta");
        salida.println("  liberar <sede> <pedido>                  devuelve las unidades apartadas");
        if (pedidos != null) {
            salida.println("  pedido <codigo> <cantidad> <destino>     registra un pedido");
        }
        if (pedidos != null && grafo != null) {
            salida.println("  entregar                                 procesa las entregas pendientes");
        }
        salida.println("  salir");
    }

    private static void exigir(String[] partes, int cantidad, String uso) {
        if (partes.length != cantidad) {
            throw new IllegalArgumentException("Uso: " + uso);
        }
    }

    private static int entero(String texto) {
        try {
            return Integer.parseInt(texto.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("No es un número: " + texto);
        }
    }
}

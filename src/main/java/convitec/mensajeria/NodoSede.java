package convitec.mensajeria;

import convitec.inventario.Inventario;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import convitec.distribucion.GrafoDistribucion;
import convitec.pedidos.GestorPedidos;
import convitec.pedidos.ValidadorRutaGrafo;
import java.nio.file.Path;
import com.sun.net.httpserver.HttpServer;
import convitec.web.ServidorWeb;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.Duration;
import java.time.ZoneId;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
/**
 * Arranca una instancia de sede: inventario con persistencia local, mensajería por RabbitMQ y una
 * consola de prueba. Se ejecuta una vez por sede, en la computadora que corresponda.
 */
public final class NodoSede {

    private NodoSede() {
    }

    public static void main(String[] args) throws IOException {
        ConfiguracionSede config;
        try {
            config = ConfiguracionSede.leer(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Error: " + e.getMessage());
            System.err.println(ConfiguracionSede.uso());
            System.exit(1);
            return;
        }

        Inventario inventario = new Inventario(config.sedes(), config.sede(), config.carpetaDatos());
        if (Files.exists(config.semilla())) {
            inventario.importarProductos(config.semilla());
        }

        Transporte transporte = new TransporteSinDuplicados(
                new TransporteRabbitMQ(config.rabbitHost(), config.rabbitPuerto(), config.usuario(), config.clave()),
                config.carpetaDatos().resolve("mensajes-procesados.txt"));
        ServicioMensajeria servicio = new ServicioMensajeria(inventario, transporte, config.timeoutMs());
        try {
            servicio.iniciar();
        } catch (IOException e) {
            System.err.println("No se pudo conectar con RabbitMQ en " + config.rabbitHost() + ":"
                    + config.rabbitPuerto() + ": " + e.getMessage());
            System.exit(1);
            return;
        }
        try {
            GrafoDistribucion grafo = GrafoDistribucion.cargar(Path.of("datos", "rutas.json"));
            GestorPedidos pedidos = new GestorPedidos(
                inventario, servicio, new ValidadorRutaGrafo(grafo), config.carpetaDatos());
            pedidos.recuperarPedidosInterrumpidos();
            int puertoWeb = switch (config.sede()) {
                case "ALA" -> 8081;
                case "LIB" -> 8082;
                case "LIM" -> 8083;
                default -> 8080;
            };
            
            HttpServer servidorWeb = ServidorWeb.iniciar(puertoWeb, config.sede(), inventario, pedidos, grafo);
            ScheduledThreadPoolExecutor programador = new ScheduledThreadPoolExecutor(1);
            programador.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
            try {
                programarSalida(programador, pedidos, grafo, config.salidas());
                new ConsolaSede(inventario, servicio,
                        new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                        System.out, pedidos, grafo).ejecutar();
            } finally {
                synchronized (programador) {
                    programador.shutdown();
                }
                servidorWeb.stop(0);
            }
        } finally {
            servicio.cerrar();
        }
    }
    
    /** Próxima salida de distribución con las horas por defecto (11:00 a. m. y 3:00 p. m.). */
    static ZonedDateTime proximaSalida(ZonedDateTime ahora) {
        return proximaSalida(ahora, ConfiguracionSede.SALIDAS_POR_DEFECTO);
    }

    /**
     * Próxima salida de distribución estrictamente después de {@code ahora}: la más cercana entre las
     * horas dadas, hoy o mañana. No ordena las horas; elige la menor distancia hacia adelante.
     */
    static ZonedDateTime proximaSalida(ZonedDateTime ahora, LocalTime[] salidas) {
        ZonedDateTime mejor = null;
        for (LocalTime hora : salidas) {
            ZonedDateTime candidata = ahora.with(hora);
            if (!candidata.isAfter(ahora)) {
                candidata = candidata.plusDays(1);
            }
            if (mejor == null || candidata.isBefore(mejor)) {
                mejor = candidata;
            }
        }
        return mejor;
    }

    private static void programarSalida(
            ScheduledExecutorService programador,
            GestorPedidos pedidos,
            GrafoDistribucion grafo,
            LocalTime[] salidas) {
        ZonedDateTime ahora = ZonedDateTime.now(ZoneId.of("America/Costa_Rica"));
        ZonedDateTime salida = proximaSalida(ahora, salidas);
        System.out.println("Próxima salida de distribución: " + salida.toLocalDateTime());
        long espera = Duration.between(ahora, salida).toNanos();

        programador.schedule(() -> {
            try {
                ServidorWeb.procesarEntregas(pedidos, grafo);
            } catch (Exception e) {
                System.err.println("Error en la entrega programada: " + e.getMessage());
            }

            synchronized (programador) {
                if (!programador.isShutdown()) {
                    programarSalida(programador, pedidos, grafo, salidas);
                }
            }
        }, espera, TimeUnit.NANOSECONDS);
    }
}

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
                programarSalida(programador, pedidos, grafo);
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
    
    /** Próxima salida de distribución (11:00 a. m. o 3:00 p. m.) estrictamente después de {@code ahora}. */
    static ZonedDateTime proximaSalida(ZonedDateTime ahora) {
        ZonedDateTime salidaManana = ahora.with(LocalTime.of(11, 0));
        ZonedDateTime salidaTarde = ahora.with(LocalTime.of(15, 0));

        if (ahora.isBefore(salidaManana)) {
            return salidaManana;
        }
        if (ahora.isBefore(salidaTarde)) {
            return salidaTarde;
        }
        return salidaManana.plusDays(1);
    }
    private static void programarSalida(
            ScheduledExecutorService programador,
            GestorPedidos pedidos,
            GrafoDistribucion grafo) {
        ZonedDateTime ahora = ZonedDateTime.now(ZoneId.of("America/Costa_Rica"));
        ZonedDateTime salida = proximaSalida(ahora);
        long espera = Duration.between(ahora, salida).toNanos();

        programador.schedule(() -> {
            try {
                ServidorWeb.procesarEntregas(pedidos, grafo);
            } catch (Exception e) {
                System.err.println("Error en la entrega programada: " + e.getMessage());
            }

            synchronized (programador) {
                if (!programador.isShutdown()) {
                    programarSalida(programador, pedidos, grafo);
                }
            }
        }, espera, TimeUnit.NANOSECONDS);
    }
}

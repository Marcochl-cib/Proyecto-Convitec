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
            try {
                new ConsolaSede(inventario, servicio,
                        new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                        System.out, pedidos, grafo).ejecutar();
            } finally {
                servidorWeb.stop(0);
            }
        } finally {
            servicio.cerrar();
        }
    }
}

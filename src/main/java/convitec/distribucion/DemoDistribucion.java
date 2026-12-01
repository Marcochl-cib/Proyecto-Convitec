package convitec.distribucion;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Arrays;

public final class DemoDistribucion {
    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Uso: java DemoDistribucion rutas.json sede [destino ...]");
            System.exit(2);
        }
        try {
            GrafoDistribucion grafo = GrafoDistribucion.cargar(Path.of(args[0]));
            String[] destinos = Arrays.copyOfRange(args, 2, args.length);
            GrafoDistribucion.Recorrido recorrido = grafo.planificar(args[1], destinos);
            for (GrafoDistribucion.Camino tramo : recorrido.tramos()) {
                System.out.printf("%s (%d min)%n", String.join(" -> ", tramo.ubicaciones()), tramo.minutos());
            }
            for (String destino : recorrido.destinosInalcanzables()) {
                System.out.printf("Entrega rechazada: %s es inalcanzable desde %s.%n", destino, args[1]);
            }
            System.out.printf("Tiempo total: %d min%n", recorrido.minutosTotales());
        } catch (IOException | IllegalArgumentException error) {
            System.err.println(error.getMessage());
            System.exit(1);
        }
    }
}

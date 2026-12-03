package convitec.distribucion;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class GrafoDistribucion {
    private static final long INFINITO = Long.MAX_VALUE;
    private static final Pattern CAMPO = Pattern.compile(
            "\\s*\"(origen|destino|tiempo)\"\\s*:\\s*(\"[^\\\\\"\\p{Cntrl}]*\"|0|[1-9][0-9]*)\\s*");
    private final String[] ubicaciones;
    private final int[][] tiempos;

    public record Camino(String[] ubicaciones, long minutos) {}

    private record Arista(String origen, String destino, int minutos) {}

    private GrafoDistribucion(Arista[] aristas) {
        String[] nombres = new String[aristas.length * 2];
        int cantidad = 0;
        for (Arista arista : aristas) {
            if (buscar(nombres, cantidad, arista.origen()) < 0) {
                nombres[cantidad++] = arista.origen();
            }
            if (buscar(nombres, cantidad, arista.destino()) < 0) {
                nombres[cantidad++] = arista.destino();
            }
        }
        ubicaciones = Arrays.copyOf(nombres, cantidad);
        tiempos = new int[cantidad][cantidad];
        for (Arista arista : aristas) {
            int origen = indice(arista.origen());
            int destino = indice(arista.destino());
            if (tiempos[origen][destino] != 0 && tiempos[origen][destino] != arista.minutos()) {
                throw new IllegalArgumentException("Tiempos contradictorios para "
                        + arista.origen() + " y " + arista.destino());
            }
            tiempos[origen][destino] = arista.minutos();
            tiempos[destino][origen] = arista.minutos();
        }
    }

    public static GrafoDistribucion cargar(Path archivo) throws IOException {
        String contenido = Files.readString(archivo).strip();
        if (!contenido.startsWith("[") || !contenido.endsWith("]")) {
            throw new IllegalArgumentException("Se esperaba un arreglo JSON de rutas");
        }
        String cuerpo = contenido.substring(1, contenido.length() - 1).strip();
        if (cuerpo.isEmpty()) {
            return new GrafoDistribucion(new Arista[0]);
        }
        String[] objetos = cuerpo.split("(?<=})\\s*,\\s*(?=\\{)", -1);
        Arista[] aristas = new Arista[objetos.length];
        for (int i = 0; i < objetos.length; i++) {
            aristas[i] = leerArista(objetos[i].strip(), i + 1);
        }
        return new GrafoDistribucion(aristas);
    }

    private static Arista leerArista(String objeto, int numero) {
        if (!objeto.startsWith("{") || !objeto.endsWith("}")) {
            throw new IllegalArgumentException("Objeto inválido en la ruta " + numero);
        }
        Matcher campo = CAMPO.matcher(objeto.substring(1, objeto.length() - 1));
        String origen = null;
        String destino = null;
        int minutos = 0;
        int posicion = 0;
        for (int i = 0; i < 3; i++) {
            campo.region(posicion, campo.regionEnd());
            if (!campo.lookingAt()) {
                throw new IllegalArgumentException("Campo inválido en la ruta " + numero);
            }
            String valor = campo.group(2);
            switch (campo.group(1)) {
                case "origen" -> origen = leerNombre(valor);
                case "destino" -> destino = leerNombre(valor);
                case "tiempo" -> minutos = Integer.parseInt(valor);
            }
            posicion = campo.end();
            if (i < 2) {
                if (posicion >= objeto.length() - 2 || objeto.charAt(posicion + 1) != ',') {
                    throw new IllegalArgumentException("Falta un separador en la ruta " + numero);
                }
                posicion++;
            }
        }
        if (posicion != objeto.length() - 2 || origen == null || destino == null || minutos <= 0) {
            throw new IllegalArgumentException("Se requieren origen, destino y tiempo positivo en la ruta " + numero);
        }
        return new Arista(origen, destino, minutos);
    }

    private static String leerNombre(String valor) {
        if (!valor.startsWith("\"")) {
            throw new IllegalArgumentException("La ubicación debe ser un texto JSON");
        }
        String nombre = valor.substring(1, valor.length() - 1).strip();
        if (nombre.isEmpty()) {
            throw new IllegalArgumentException("La ubicación no puede estar vacía");
        }
        return nombre;
    }

    private static int buscar(String[] nombres, int cantidad, String nombre) {
        for (int i = 0; i < cantidad; i++) {
            if (nombres[i].equals(nombre)) {
                return i;
            }
        }
        return -1;
    }

    private int indice(String nombre) {
        return buscar(ubicaciones, ubicaciones.length, nombre);
    }

    private int exigirUbicacion(String nombre) {
        int indice = indice(nombre);
        if (indice < 0) {
            throw new IllegalArgumentException("Ubicación desconocida: " + nombre);
        }
        return indice;
    }

    /** Nombres de todas las ubicaciones del grafo, en el orden en que aparecen en el JSON de rutas. */
    public String[] ubicaciones() {
        return ubicaciones.clone();
    }

    public boolean esAlcanzable(String origen, String destino) {
        return caminoMinimo(origen, destino) != null;
    }

    public Camino caminoMinimo(String origen, String destino) {
        int inicio = exigirUbicacion(origen);
        int fin = exigirUbicacion(destino);
        return dijkstra(inicio).caminoHasta(fin);
    }

    public record Recorrido(Camino[] tramos, String[] destinosInalcanzables, long minutosTotales) {}

    public Recorrido planificar(String sede, String[] destinosPendientes) {
        int actual = exigirUbicacion(sede);
        boolean[] pendientes = new boolean[ubicaciones.length];
        for (String destino : destinosPendientes) {
            pendientes[exigirUbicacion(destino)] = true;
        }
        Camino[] tramos = new Camino[ubicaciones.length];
        int entregados = 0;
        long total = 0;
        while (true) {
            Calculo calculo = dijkstra(actual);
            int siguiente = masCercano(calculo.distancias, pendientes);
            if (siguiente < 0) {
                break;
            }
            Camino camino = calculo.caminoHasta(siguiente);
            tramos[entregados++] = camino;
            total += camino.minutos();
            pendientes[siguiente] = false;
            actual = siguiente;
        }

        String[] inalcanzables = new String[ubicaciones.length];
        int cantidad = 0;
        for (int i = 0; i < pendientes.length; i++) {
            if (pendientes[i]) {
                inalcanzables[cantidad++] = ubicaciones[i];
            }
        }
        return new Recorrido(Arrays.copyOf(tramos, entregados),
                Arrays.copyOf(inalcanzables, cantidad), total);
    }

    private static int masCercano(long[] distancias, boolean[] candidatos) {
        int mejor = -1;
        long menorDistancia = INFINITO;
        for (int i = 0; i < candidatos.length; i++) {
            if (candidatos[i] && distancias[i] < menorDistancia) {
                mejor = i;
                menorDistancia = distancias[i];
            }
        }
        return mejor;
    }

    private Calculo dijkstra(int inicio) {
        int cantidad = ubicaciones.length;
        long[] distancias = new long[cantidad];
        int[] anterior = new int[cantidad];
        boolean[] sinVisitar = new boolean[cantidad];
        Arrays.fill(distancias, INFINITO);
        Arrays.fill(anterior, -1);
        Arrays.fill(sinVisitar, true);
        distancias[inicio] = 0;

        int actual = masCercano(distancias, sinVisitar);
        while (actual >= 0) {
            sinVisitar[actual] = false;
            for (int vecino = 0; vecino < cantidad; vecino++) {
                int peso = tiempos[actual][vecino];
                if (sinVisitar[vecino] && peso > 0 && distancias[actual] + peso < distancias[vecino]) {
                    distancias[vecino] = distancias[actual] + peso;
                    anterior[vecino] = actual;
                }
            }
            actual = masCercano(distancias, sinVisitar);
        }
        return new Calculo(distancias, anterior);
    }

    private final class Calculo {
        private final long[] distancias;
        private final int[] anterior;

        private Calculo(long[] distancias, int[] anterior) {
            this.distancias = distancias;
            this.anterior = anterior;
        }

        private Camino caminoHasta(int destino) {
            if (distancias[destino] == INFINITO) {
                return null;
            }
            int cantidad = 0;
            for (int nodo = destino; nodo >= 0; nodo = anterior[nodo]) {
                cantidad++;
            }
            String[] camino = new String[cantidad];
            for (int nodo = destino; nodo >= 0; nodo = anterior[nodo]) {
                camino[--cantidad] = ubicaciones[nodo];
            }
            return new Camino(camino, distancias[destino]);
        }
    }
}

package convitec.mensajeria;

import java.nio.file.Path;

/**
 * Configuración de una instancia de sede, leída de los argumentos de la línea de comandos:
 * {@code --sede SJO --rabbit-host 192.168.0.10}. Lo que no se indica toma un valor por defecto.
 */
public record ConfiguracionSede(String sede, String[] sedes, String rabbitHost, int rabbitPuerto,
        String usuario, String clave, Path carpetaDatos, Path semilla, long timeoutMs) {

    public static final String[] SEDES_POR_DEFECTO = {"LIB", "ALA", "SJO", "LIM"};

    public static String uso() {
        return String.join(System.lineSeparator(),
                "Uso: NodoSede --sede <CODIGO> [opciones]",
                "  --sede <CODIGO>        código de esta sede (obligatorio)",
                "  --sedes <A,B,C,D>      códigos de todas las sedes (por defecto LIB,ALA,SJO,LIM)",
                "  --rabbit-host <host>   máquina donde corre RabbitMQ (por defecto localhost)",
                "  --rabbit-puerto <n>    puerto de RabbitMQ (por defecto 5672)",
                "  --usuario <texto>      usuario de RabbitMQ (por defecto guest)",
                "  --clave <texto>        clave de RabbitMQ (por defecto guest)",
                "  --datos <carpeta>      carpeta de datos (por defecto datos/<CODIGO>)",
                "  --semilla <archivo>    catálogo inicial (por defecto datos/productos-semilla.json)",
                "  --timeout <ms>         espera máxima de una reserva remota (por defecto 5000)");
    }

    /** Lanza IllegalArgumentException con un mensaje claro si los argumentos no son válidos. */
    public static ConfiguracionSede leer(String[] args) {
        String sede = null;
        String[] sedes = SEDES_POR_DEFECTO;
        String host = "localhost";
        int puerto = 5672;
        String usuario = "guest";
        String clave = "guest";
        String datos = null;
        String semilla = "datos/productos-semilla.json";
        long timeout = 5000;

        for (int i = 0; i < args.length; i += 2) {
            String opcion = args[i];
            if (i + 1 >= args.length) {
                throw new IllegalArgumentException("Falta el valor de " + opcion);
            }
            String valor = args[i + 1];
            switch (opcion) {
                case "--sede" -> sede = valor.strip();
                case "--sedes" -> sedes = dividir(valor);
                case "--rabbit-host" -> host = valor.strip();
                case "--rabbit-puerto" -> puerto = (int) numero(opcion, valor);
                case "--usuario" -> usuario = valor;
                case "--clave" -> clave = valor;
                case "--datos" -> datos = valor;
                case "--semilla" -> semilla = valor;
                case "--timeout" -> timeout = numero(opcion, valor);
                default -> throw new IllegalArgumentException("Opción desconocida: " + opcion);
            }
        }
        if (sede == null || sede.isEmpty()) {
            throw new IllegalArgumentException("Falta --sede");
        }
        boolean conocida = false;
        for (String s : sedes) {
            conocida |= s.equals(sede);
        }
        if (!conocida) {
            throw new IllegalArgumentException("La sede " + sede + " no está en la lista de sedes");
        }
        if (puerto < 1 || puerto > 65535) {
            throw new IllegalArgumentException("El puerto de RabbitMQ debe estar entre 1 y 65535");
        }
        if (timeout <= 0) {
            throw new IllegalArgumentException("El timeout debe ser positivo");
        }
        if (host.isEmpty()) {
            throw new IllegalArgumentException("El host de RabbitMQ no puede estar vacío");
        }
        return new ConfiguracionSede(sede, sedes, host, puerto, usuario, clave,
                Path.of(datos != null ? datos : "datos/" + sede), Path.of(semilla), timeout);
    }

    private static long numero(String opcion, String valor) {
        try {
            return Long.parseLong(valor.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(opcion + " debe ser un número: " + valor);
        }
    }

    private static String[] dividir(String texto) {
        String[] partes = texto.split(",", -1);
        for (int i = 0; i < partes.length; i++) {
            partes[i] = partes[i].strip();
            if (partes[i].isEmpty()) {
                throw new IllegalArgumentException("La lista de sedes tiene un código vacío");
            }
        }
        return partes;
    }
}

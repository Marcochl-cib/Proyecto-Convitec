package convitec.mensajeria;

import java.nio.file.Path;
import java.time.LocalTime;

/**
 * Configuración de una instancia de sede, leída de los argumentos de la línea de comandos:
 * {@code --sede SJO --rabbit-host 192.168.0.10}. Lo que no se indica toma un valor por defecto.
 */
public record ConfiguracionSede(String sede, String[] sedes, String rabbitHost, int rabbitPuerto,
        String usuario, String clave, Path carpetaDatos, Path semilla, long timeoutMs, LocalTime[] salidas) {

    public static final String[] SEDES_POR_DEFECTO = {"LIB", "ALA", "SJO", "LIM"};

    /** Horas de salida de distribución por defecto: 11:00 a. m. y 3:00 p. m. */
    public static final LocalTime[] SALIDAS_POR_DEFECTO = {LocalTime.of(11, 0), LocalTime.of(15, 0)};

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
                "  --timeout <ms>         espera máxima de una reserva remota (por defecto 5000)",
                "  --salidas <HH:mm,...>  horas de salida de distribución, hora de Costa Rica (por defecto 11:00,15:00)");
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
        LocalTime[] salidas = SALIDAS_POR_DEFECTO;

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
                case "--salidas" -> salidas = horas(valor);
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
                Path.of(datos != null ? datos : "datos/" + sede), Path.of(semilla), timeout, salidas);
    }

    private static long numero(String opcion, String valor) {
        try {
            return Long.parseLong(valor.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(opcion + " debe ser un número: " + valor);
        }
    }

    /** Lee horas con formato H:mm o HH:mm separadas por coma, por ejemplo {@code 14:30,15:00}. */
    private static LocalTime[] horas(String texto) {
        String[] partes = texto.split(",", -1);
        LocalTime[] horas = new LocalTime[partes.length];
        for (int i = 0; i < partes.length; i++) {
            String parte = partes[i].strip();
            String[] campos = parte.split(":", -1);
            if (campos.length != 2 || !soloDigitos(campos[0], 2) || !soloDigitos(campos[1], 2)) {
                throw new IllegalArgumentException("Hora de salida inválida: '" + parte + "' (use HH:mm)");
            }
            int hora = Integer.parseInt(campos[0]);
            int minuto = Integer.parseInt(campos[1]);
            if (hora > 23 || minuto > 59) {
                throw new IllegalArgumentException("Hora de salida fuera de rango: '" + parte + "'");
            }
            horas[i] = LocalTime.of(hora, minuto);
        }
        return horas;
    }

    private static boolean soloDigitos(String texto, int maximo) {
        if (texto.isEmpty() || texto.length() > maximo) {
            return false;
        }
        for (int i = 0; i < texto.length(); i++) {
            if (texto.charAt(i) < '0' || texto.charAt(i) > '9') {
                return false;
            }
        }
        return true;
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

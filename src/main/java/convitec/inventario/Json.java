package convitec.inventario;

/**
 * JSON mínimo para los archivos de la sede: un arreglo de objetos planos cuyos valores
 * son textos o enteros. Lectura en una sola pasada O(tamaño del texto), sin expresiones
 * regulares ni colecciones del lenguaje. Es pública para que otros módulos (por ejemplo,
 * pedidos) guarden sus archivos con el mismo formato sin duplicar el lector.
 */
public final class Json {

    private Json() {
    }

    /** Objeto plano leído de un archivo. */
    public static final class Objeto {
        private String[] claves = new String[8];
        private String[] valores = new String[8];
        private boolean[] esTexto = new boolean[8];
        private int cantidad;

        private void agregar(String clave, String valor, boolean texto) {
            for (int i = 0; i < cantidad; i++) {
                if (claves[i].equals(clave)) {
                    throw new IllegalArgumentException("Campo repetido: " + clave);
                }
            }
            if (cantidad == claves.length) {
                claves = copiar(claves, cantidad * 2);
                valores = copiar(valores, cantidad * 2);
                boolean[] mayor = new boolean[cantidad * 2];
                System.arraycopy(esTexto, 0, mayor, 0, cantidad);
                esTexto = mayor;
            }
            claves[cantidad] = clave;
            valores[cantidad] = valor;
            esTexto[cantidad++] = texto;
        }

        private int indice(String clave) {
            for (int i = 0; i < cantidad; i++) {
                if (claves[i].equals(clave)) {
                    return i;
                }
            }
            throw new IllegalArgumentException("Falta el campo \"" + clave + "\"");
        }

        public String texto(String clave) {
            int i = indice(clave);
            if (!esTexto[i]) {
                throw new IllegalArgumentException("El campo \"" + clave + "\" debe ser texto");
            }
            return valores[i];
        }

        public long entero(String clave) {
            int i = indice(clave);
            if (esTexto[i]) {
                throw new IllegalArgumentException("El campo \"" + clave + "\" debe ser un número");
            }
            try {
                return Long.parseLong(valores[i]);
            } catch (NumberFormatException error) {
                throw new IllegalArgumentException("Número fuera de rango en \"" + clave + "\"");
            }
        }

        public int enteroInt(String clave) {
            long valor = entero(clave);
            if (valor < Integer.MIN_VALUE || valor > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("Número fuera de rango en \"" + clave + "\"");
            }
            return (int) valor;
        }
    }

    /** Construye un arreglo JSON con un objeto por línea. */
    public static final class Escritor {
        private final StringBuilder texto = new StringBuilder("[");
        private boolean hayObjetos;
        private boolean hayCampos;

        public Escritor objeto() {
            if (hayObjetos) {
                texto.append("},");
            }
            texto.append("\n  {");
            hayObjetos = true;
            hayCampos = false;
            return this;
        }

        public Escritor campo(String clave, String valor) {
            separar(clave);
            escribirTexto(valor);
            return this;
        }

        public Escritor campo(String clave, long valor) {
            separar(clave);
            texto.append(valor);
            return this;
        }

        public String terminar() {
            return texto.append(hayObjetos ? "}\n]\n" : "]\n").toString();
        }

        private void separar(String clave) {
            if (hayCampos) {
                texto.append(", ");
            }
            hayCampos = true;
            escribirTexto(clave);
            texto.append(": ");
        }

        private void escribirTexto(String valor) {
            texto.append('"');
            for (int i = 0; i < valor.length(); i++) {
                char c = valor.charAt(i);
                switch (c) {
                    case '"' -> texto.append("\\\"");
                    case '\\' -> texto.append("\\\\");
                    case '\n' -> texto.append("\\n");
                    case '\r' -> texto.append("\\r");
                    case '\t' -> texto.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            texto.append(String.format("\\u%04x", (int) c));
                        } else {
                            texto.append(c);
                        }
                    }
                }
            }
            texto.append('"');
        }
    }

    public static Objeto[] leerArreglo(String json) {
        return new Lector(json).leerArreglo();
    }

    private static final class Lector {
        private final String texto;
        private int posicion;

        private Lector(String texto) {
            this.texto = texto;
        }

        private Objeto[] leerArreglo() {
            esperar('[');
            Objeto[] objetos = new Objeto[16];
            int cantidad = 0;
            if (!consumir(']')) {
                do {
                    if (cantidad == objetos.length) {
                        objetos = copiar(objetos, cantidad * 2);
                    }
                    objetos[cantidad++] = leerObjeto();
                } while (consumir(','));
                esperar(']');
            }
            saltarEspacios();
            if (posicion != texto.length()) {
                throw error("Contenido extra al final");
            }
            return copiar(objetos, cantidad);
        }

        private Objeto leerObjeto() {
            esperar('{');
            Objeto objeto = new Objeto();
            if (consumir('}')) {
                return objeto;
            }
            do {
                saltarEspacios();
                String clave = leerTexto();
                esperar(':');
                saltarEspacios();
                if (posicion < texto.length() && texto.charAt(posicion) == '"') {
                    objeto.agregar(clave, leerTexto(), true);
                } else {
                    objeto.agregar(clave, leerEntero(), false);
                }
            } while (consumir(','));
            esperar('}');
            return objeto;
        }

        private String leerTexto() {
            if (posicion >= texto.length() || texto.charAt(posicion) != '"') {
                throw error("Se esperaba un texto");
            }
            posicion++;
            StringBuilder valor = new StringBuilder();
            while (posicion < texto.length()) {
                char c = texto.charAt(posicion++);
                if (c == '"') {
                    return valor.toString();
                }
                if (c < 0x20) {
                    throw error("Carácter de control sin escapar");
                }
                if (c != '\\') {
                    valor.append(c);
                    continue;
                }
                if (posicion >= texto.length()) {
                    break;
                }
                char escape = texto.charAt(posicion++);
                switch (escape) {
                    case '"', '\\', '/' -> valor.append(escape);
                    case 'b' -> valor.append('\b');
                    case 'f' -> valor.append('\f');
                    case 'n' -> valor.append('\n');
                    case 'r' -> valor.append('\r');
                    case 't' -> valor.append('\t');
                    case 'u' -> {
                        if (posicion + 4 > texto.length()) {
                            throw error("Escape \\u incompleto");
                        }
                        try {
                            valor.append((char) Integer.parseInt(texto.substring(posicion, posicion + 4), 16));
                        } catch (NumberFormatException e) {
                            throw error("Escape \\u inválido");
                        }
                        posicion += 4;
                    }
                    default -> throw error("Escape inválido");
                }
            }
            throw error("Texto sin cerrar");
        }

        private String leerEntero() {
            int inicio = posicion;
            if (posicion < texto.length() && texto.charAt(posicion) == '-') {
                posicion++;
            }
            int digitos = posicion;
            while (posicion < texto.length() && Character.isDigit(texto.charAt(posicion))) {
                posicion++;
            }
            if (posicion == digitos) {
                throw error("Se esperaba un texto o un entero");
            }
            return texto.substring(inicio, posicion);
        }

        private boolean consumir(char esperado) {
            saltarEspacios();
            if (posicion < texto.length() && texto.charAt(posicion) == esperado) {
                posicion++;
                return true;
            }
            return false;
        }

        private void esperar(char esperado) {
            if (!consumir(esperado)) {
                throw error("Se esperaba '" + esperado + "'");
            }
        }

        private void saltarEspacios() {
            while (posicion < texto.length() && Character.isWhitespace(texto.charAt(posicion))) {
                posicion++;
            }
        }

        private IllegalArgumentException error(String mensaje) {
            return new IllegalArgumentException("JSON inválido en la posición " + posicion + ": " + mensaje);
        }
    }

    private static <T> T[] copiar(T[] origen, int tamano) {
        return java.util.Arrays.copyOf(origen, tamano);
    }
}

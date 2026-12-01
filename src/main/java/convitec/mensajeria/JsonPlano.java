package convitec.mensajeria;

import java.util.Arrays;

/**
 * Lector y escritor de objetos JSON planos: {"clave":"valor", ...} con valores de texto.
 * Los mensajes entre sedes solo necesitan eso. Sin colecciones nativas: usa arreglos.
 */
final class JsonPlano {

    private JsonPlano() {
    }

    /** Campos de un objeto leído. */
    static final class Campos {
        private String[] claves = new String[16];
        private String[] valores = new String[16];
        private int cantidad;

        void agregar(String clave, String valor) {
            if (get(clave) != null) {
                throw new IllegalArgumentException("Campo repetido: " + clave);
            }
            if (cantidad == claves.length) {
                claves = Arrays.copyOf(claves, cantidad * 2);
                valores = Arrays.copyOf(valores, cantidad * 2);
            }
            claves[cantidad] = clave;
            valores[cantidad++] = valor;
        }

        /** Valor del campo, o null si no existe. */
        String get(String clave) {
            for (int i = 0; i < cantidad; i++) {
                if (claves[i].equals(clave)) {
                    return valores[i];
                }
            }
            return null;
        }
    }

    /** Construye un objeto JSON. Los valores null se omiten. */
    static final class Escritor {
        private final StringBuilder texto = new StringBuilder("{");
        private boolean primero = true;

        Escritor campo(String clave, String valor) {
            if (valor == null) {
                return this;
            }
            if (!primero) {
                texto.append(',');
            }
            primero = false;
            escribirTexto(clave);
            texto.append(':');
            escribirTexto(valor);
            return this;
        }

        String construir() {
            return texto + "}";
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

    /** Lee un objeto JSON plano. Lanza IllegalArgumentException si está mal formado. */
    static Campos leer(String json) {
        if (json == null) {
            throw new IllegalArgumentException("El mensaje está vacío");
        }
        return new Lector(json).objeto();
    }

    private static final class Lector {
        private final String texto;
        private int posicion;

        Lector(String texto) {
            this.texto = texto;
        }

        Campos objeto() {
            Campos campos = new Campos();
            saltar();
            esperar('{');
            saltar();
            if (actual() == '}') {
                posicion++;
            } else {
                while (true) {
                    saltar();
                    String clave = cadena();
                    saltar();
                    esperar(':');
                    saltar();
                    campos.agregar(clave, cadena());
                    saltar();
                    char c = siguiente();
                    if (c == '}') {
                        break;
                    }
                    if (c != ',') {
                        throw error("se esperaba ',' o '}'");
                    }
                }
            }
            saltar();
            if (posicion != texto.length()) {
                throw error("hay texto después del objeto");
            }
            return campos;
        }

        private String cadena() {
            esperar('"');
            StringBuilder valor = new StringBuilder();
            while (true) {
                char c = siguiente();
                if (c == '"') {
                    return valor.toString();
                }
                if (c != '\\') {
                    valor.append(c);
                    continue;
                }
                char escape = siguiente();
                switch (escape) {
                    case '"', '\\', '/' -> valor.append(escape);
                    case 'n' -> valor.append('\n');
                    case 'r' -> valor.append('\r');
                    case 't' -> valor.append('\t');
                    case 'b' -> valor.append('\b');
                    case 'f' -> valor.append('\f');
                    case 'u' -> {
                        if (posicion + 4 > texto.length()) {
                            throw error("secuencia \\u incompleta");
                        }
                        try {
                            valor.append((char) Integer.parseInt(texto.substring(posicion, posicion + 4), 16));
                        } catch (NumberFormatException e) {
                            throw error("secuencia \\u inválida");
                        }
                        posicion += 4;
                    }
                    default -> throw error("escape inválido \\" + escape);
                }
            }
        }

        private void saltar() {
            while (posicion < texto.length() && Character.isWhitespace(texto.charAt(posicion))) {
                posicion++;
            }
        }

        private char actual() {
            if (posicion >= texto.length()) {
                throw error("el texto terminó antes de tiempo");
            }
            return texto.charAt(posicion);
        }

        private char siguiente() {
            char c = actual();
            posicion++;
            return c;
        }

        private void esperar(char esperado) {
            if (siguiente() != esperado) {
                posicion--;
                throw error("se esperaba '" + esperado + "'");
            }
        }

        private IllegalArgumentException error(String detalle) {
            return new IllegalArgumentException("Mensaje JSON mal formado en la posición " + posicion + ": " + detalle);
        }
    }
}

package convitec.mensajeria;

import convitec.inventario.Producto;

/** Convierte mensajes a JSON y de vuelta. Todos los valores viajan como texto. */
public final class CodecMensaje {

    private static final char SEPARADOR = ',';

    private CodecMensaje() {
    }

    public static String codificar(Mensaje m) {
        JsonPlano.Escritor json = new JsonPlano.Escritor()
                .campo("id", m.id())
                .campo("tipo", m.tipo().name())
                .campo("origen", m.origen());
        switch (m.tipo()) {
            case SYNC -> {
                Producto p = m.producto();
                if (p == null) {
                    throw new IllegalArgumentException("Un mensaje SYNC necesita producto");
                }
                json.campo("codigo", p.codigo()).campo("nombre", p.nombre())
                        .campo("descripcion", p.descripcion()).campo("categoria", p.categoria())
                        .campo("precio", Long.toString(p.precio()))
                        .campo("disponible", Integer.toString(m.disponible()));
            }
            case SYNC_SOLICITUD -> {
            }
            case RESERVAR -> json.campo("destino", m.destino()).campo("idPedido", m.idPedido())
                    .campo("correlacion", m.correlacion())
                    .campo("codigos", unirCodigos(m.codigos()))
                    .campo("cantidades", unirCantidades(m.cantidades()));
            case RESPUESTA_RESERVA -> json.campo("destino", m.destino()).campo("idPedido", m.idPedido())
                    .campo("correlacion", m.correlacion())
                    .campo("resultado", Boolean.toString(m.resultado()));
            case CONFIRMAR, LIBERAR -> json.campo("destino", m.destino()).campo("idPedido", m.idPedido());
        }
        return json.construir();
    }

    /** Lanza IllegalArgumentException si el texto no es un mensaje válido. */
    public static Mensaje decodificar(String texto) {
        JsonPlano.Campos c = JsonPlano.leer(texto);
        String id = exigir(c, "id");
        String origen = exigir(c, "origen");
        TipoMensaje tipo;
        try {
            tipo = TipoMensaje.valueOf(exigir(c, "tipo"));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Tipo de mensaje desconocido: " + c.get("tipo"));
        }
        return switch (tipo) {
            case SYNC -> new Mensaje(id, tipo, origen, null, null, null, false,
                    new Producto(exigir(c, "codigo"), exigir(c, "nombre"), c.get("descripcion"),
                            exigir(c, "categoria"), entero(c, "precio")),
                    (int) entero(c, "disponible"), null, null);
            case SYNC_SOLICITUD -> new Mensaje(id, tipo, origen, null, null, null, false, null, 0, null, null);
            case RESERVAR -> {
                String[] codigos = exigir(c, "codigos").split(String.valueOf(SEPARADOR), -1);
                String[] textos = exigir(c, "cantidades").split(String.valueOf(SEPARADOR), -1);
                if (codigos.length != textos.length) {
                    throw new IllegalArgumentException("codigos y cantidades no coinciden");
                }
                int[] cantidades = new int[textos.length];
                for (int i = 0; i < textos.length; i++) {
                    cantidades[i] = convertir(textos[i], "cantidades");
                }
                yield new Mensaje(id, tipo, origen, exigir(c, "destino"), exigir(c, "idPedido"),
                        exigir(c, "correlacion"), false, null, 0, codigos, cantidades);
            }
            case RESPUESTA_RESERVA -> new Mensaje(id, tipo, origen, exigir(c, "destino"),
                    exigir(c, "idPedido"), exigir(c, "correlacion"),
                    Boolean.parseBoolean(exigir(c, "resultado")), null, 0, null, null);
            case CONFIRMAR, LIBERAR -> new Mensaje(id, tipo, origen, exigir(c, "destino"),
                    exigir(c, "idPedido"), null, false, null, 0, null, null);
        };
    }

    private static String exigir(JsonPlano.Campos campos, String clave) {
        String valor = campos.get(clave);
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("Falta el campo " + clave + " en el mensaje");
        }
        return valor;
    }

    private static long entero(JsonPlano.Campos campos, String clave) {
        try {
            return Long.parseLong(exigir(campos, clave).strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El campo " + clave + " no es un número");
        }
    }

    private static int convertir(String texto, String campo) {
        try {
            return Integer.parseInt(texto.strip());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("El campo " + campo + " no es un número");
        }
    }

    private static String unirCodigos(String[] codigos) {
        if (codigos.length == 0) {
            throw new IllegalArgumentException("Un mensaje RESERVAR necesita al menos un código");
        }
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < codigos.length; i++) {
            if (codigos[i] == null || codigos[i].isBlank() || codigos[i].indexOf(SEPARADOR) >= 0) {
                throw new IllegalArgumentException("Código de producto inválido para mensaje: " + codigos[i]);
            }
            if (i > 0) {
                texto.append(SEPARADOR);
            }
            texto.append(codigos[i]);
        }
        return texto.toString();
    }

    private static String unirCantidades(int[] cantidades) {
        StringBuilder texto = new StringBuilder();
        for (int i = 0; i < cantidades.length; i++) {
            if (i > 0) {
                texto.append(SEPARADOR);
            }
            texto.append(cantidades[i]);
        }
        return texto.toString();
    }
}

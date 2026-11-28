package convitec.mensajeria;

import convitec.inventario.Producto;
import java.util.UUID;

/**
 * Mensaje entre sedes. Solo se usan los campos que corresponden al tipo; el resto queda
 * en null, false, 0 o vacío. Cada mensaje tiene un id único, que permite descartar
 * duplicados (RabbitMQ puede entregar un mensaje más de una vez).
 */
public record Mensaje(String id, TipoMensaje tipo, String origen, String destino, String idPedido,
        String correlacion, boolean resultado, Producto producto, int disponible,
        String[] codigos, int[] cantidades) {

    public Mensaje {
        exigir(id, "id");
        exigir(origen, "origen");
        if (tipo == null) {
            throw new IllegalArgumentException("El tipo del mensaje es obligatorio");
        }
        codigos = codigos == null ? new String[0] : codigos.clone();
        cantidades = cantidades == null ? new int[0] : cantidades.clone();
    }

    private static void exigir(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("El campo " + campo + " del mensaje es obligatorio");
        }
    }

    private static String nuevoId() {
        return UUID.randomUUID().toString();
    }

    public static Mensaje sync(String origen, Producto producto, int disponible) {
        return new Mensaje(nuevoId(), TipoMensaje.SYNC, origen, null, null, null, false,
                producto, disponible, null, null);
    }

    public static Mensaje solicitudSync(String origen) {
        return new Mensaje(nuevoId(), TipoMensaje.SYNC_SOLICITUD, origen, null, null, null,
                false, null, 0, null, null);
    }

    public static Mensaje reservar(String origen, String destino, String idPedido,
            String correlacion, String[] codigos, int[] cantidades) {
        return new Mensaje(nuevoId(), TipoMensaje.RESERVAR, origen, destino, idPedido, correlacion,
                false, null, 0, codigos, cantidades);
    }

    public static Mensaje respuestaReserva(String origen, String destino, String idPedido,
            String correlacion, boolean resultado) {
        return new Mensaje(nuevoId(), TipoMensaje.RESPUESTA_RESERVA, origen, destino, idPedido,
                correlacion, resultado, null, 0, null, null);
    }

    public static Mensaje confirmar(String origen, String destino, String idPedido) {
        return new Mensaje(nuevoId(), TipoMensaje.CONFIRMAR, origen, destino, idPedido, null,
                false, null, 0, null, null);
    }

    public static Mensaje liberar(String origen, String destino, String idPedido) {
        return new Mensaje(nuevoId(), TipoMensaje.LIBERAR, origen, destino, idPedido, null,
                false, null, 0, null, null);
    }
}

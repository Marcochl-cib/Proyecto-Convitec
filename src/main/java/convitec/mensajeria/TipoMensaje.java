package convitec.mensajeria;

/** Tipos de mensaje que se intercambian las sedes. */
public enum TipoMensaje {
    /** Una sede informa la disponibilidad de un producto (se difunde a todas). */
    SYNC,
    /** Una sede pide a las demás que vuelvan a publicar su inventario (se difunde a todas). */
    SYNC_SOLICITUD,
    /** Pide a una sede apartar unidades para un pedido. */
    RESERVAR,
    /** Respuesta de la sede proveedora a un RESERVAR. */
    RESPUESTA_RESERVA,
    /** Convierte la reserva de un pedido en venta. */
    CONFIRMAR,
    /** Devuelve al inventario las unidades apartadas para un pedido. */
    LIBERAR
}

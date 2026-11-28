package convitec.mensajeria;

/** Quien procesa los mensajes que llegan a una sede. */
@FunctionalInterface
public interface ReceptorMensajes {
    void recibir(Mensaje mensaje);
}

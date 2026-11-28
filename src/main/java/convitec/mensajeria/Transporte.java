package convitec.mensajeria;

import java.io.IOException;

/**
 * Canal por el que las sedes se pasan mensajes. Hay una implementación con RabbitMQ y otra en
 * memoria para las pruebas, así la lógica de {@link ServicioMensajeria} no depende del broker.
 */
public interface Transporte {

    /** Conecta la sede y empieza a entregar al receptor los mensajes dirigidos a ella o difundidos. */
    void iniciar(String sedeLocal, ReceptorMensajes receptor) throws IOException;

    /** Envía un mensaje a una sede en particular. */
    void enviar(String sedeDestino, Mensaje mensaje) throws IOException;

    /** Envía un mensaje a todas las sedes (incluida la propia). */
    void difundir(Mensaje mensaje) throws IOException;

    /** Cierra la conexión. No lanza excepciones. */
    void cerrar();
}

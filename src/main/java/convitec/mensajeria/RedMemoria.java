package convitec.mensajeria;

import java.io.IOException;

/**
 * Red de mensajes en memoria para pruebas: varias sedes en una misma JVM, sin RabbitMQ. La entrega
 * es inmediata y pasa cada mensaje por {@link CodecMensaje}, igual que en una red real. Permite
 * simular una sede caída ({@link #desconectar}) y reenviar mensajes viejos ({@link #inyectar}).
 */
public final class RedMemoria {

    private final String[] sedes;
    private final Nodo[] nodos;
    private final boolean[] desconectada;
    private final Mensaje[] ultimos = new Mensaje[TipoMensaje.values().length];

    public RedMemoria(String... sedes) {
        this.sedes = sedes.clone();
        this.nodos = new Nodo[sedes.length];
        this.desconectada = new boolean[sedes.length];
    }

    /** Transporte de una sede de esta red. */
    public synchronized Transporte crear(String sede) {
        int i = indice(sede);
        nodos[i] = new Nodo(sede);
        return nodos[i];
    }

    /** Los mensajes dirigidos a una sede desconectada se pierden. */
    public synchronized void desconectar(String sede) {
        desconectada[indice(sede)] = true;
    }

    public synchronized void reconectar(String sede) {
        desconectada[indice(sede)] = false;
    }

    /** Último mensaje enviado de ese tipo, o null. Sirve para reenviarlo como duplicado. */
    public synchronized Mensaje ultimo(TipoMensaje tipo) {
        return ultimos[tipo.ordinal()];
    }

    /** Entrega un mensaje a una sede como si acabara de llegar por la red. */
    public void inyectar(String sede, Mensaje mensaje) {
        entregar(indice(sede), mensaje);
    }

    private int indice(String sede) {
        for (int i = 0; i < sedes.length; i++) {
            if (sedes[i].equals(sede)) {
                return i;
            }
        }
        throw new IllegalArgumentException("Sede desconocida: " + sede);
    }

    private void registrar(Mensaje mensaje) {
        synchronized (this) {
            ultimos[mensaje.tipo().ordinal()] = mensaje;
        }
    }

    private void entregar(int destino, Mensaje mensaje) {
        ReceptorMensajes receptor;
        synchronized (this) {
            if (desconectada[destino] || nodos[destino] == null || nodos[destino].receptor == null) {
                return;
            }
            receptor = nodos[destino].receptor;
        }
        receptor.recibir(CodecMensaje.decodificar(CodecMensaje.codificar(mensaje)));
    }

    private final class Nodo implements Transporte {
        private final String sede;
        private volatile ReceptorMensajes receptor;

        Nodo(String sede) {
            this.sede = sede;
        }

        @Override
        public void iniciar(String sedeLocal, ReceptorMensajes receptor) {
            this.receptor = receptor;
        }

        @Override
        public void enviar(String sedeDestino, Mensaje mensaje) throws IOException {
            if (receptor == null) {
                throw new IOException("La sede " + sede + " no ha iniciado su transporte");
            }
            registrar(mensaje);
            entregar(indice(sedeDestino), mensaje);
        }

        @Override
        public void difundir(Mensaje mensaje) throws IOException {
            if (receptor == null) {
                throw new IOException("La sede " + sede + " no ha iniciado su transporte");
            }
            registrar(mensaje);
            for (int i = 0; i < sedes.length; i++) {
                entregar(i, mensaje);
            }
        }

        @Override
        public void cerrar() {
            receptor = null;
        }
    }
}

package convitec.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TransporteSinDuplicadosTest {

    private static final class Contador implements ReceptorMensajes {
        int recibidos;

        @Override
        public void recibir(Mensaje mensaje) {
            recibidos++;
        }
    }

    @Test
    void descartaElMismoIdRepetido(@TempDir Path carpeta) throws IOException {
        RedMemoria red = new RedMemoria("LIB", "SJO");
        Transporte sjo = new TransporteSinDuplicados(red.crear("SJO"), carpeta.resolve("ids.txt"));
        Contador contador = new Contador();
        sjo.iniciar("SJO", contador);

        Mensaje m = Mensaje.liberar("LIB", "SJO", "PED-1");
        red.inyectar("SJO", m);
        red.inyectar("SJO", m);
        red.inyectar("SJO", Mensaje.liberar("LIB", "SJO", "PED-1")); // otro mensaje (otro id)
        assertEquals(2, contador.recibidos);
    }

    @Test
    void recuerdaLosIdsDespuesDeReiniciar(@TempDir Path carpeta) throws IOException {
        Path archivo = carpeta.resolve("datos").resolve("ids.txt");
        Mensaje m = Mensaje.liberar("LIB", "SJO", "PED-1");

        RedMemoria red1 = new RedMemoria("LIB", "SJO");
        Contador antes = new Contador();
        new TransporteSinDuplicados(red1.crear("SJO"), archivo).iniciar("SJO", antes);
        red1.inyectar("SJO", m);
        assertEquals(1, antes.recibidos);

        RedMemoria red2 = new RedMemoria("LIB", "SJO");
        Contador despues = new Contador();
        new TransporteSinDuplicados(red2.crear("SJO"), archivo).iniciar("SJO", despues);
        red2.inyectar("SJO", m);
        assertEquals(0, despues.recibidos);
    }

    @Test
    void siElReceptorFallaElMensajeSePuedeReintentar(@TempDir Path carpeta) throws IOException {
        RedMemoria red = new RedMemoria("LIB", "SJO");
        Transporte sjo = new TransporteSinDuplicados(red.crear("SJO"), carpeta.resolve("ids.txt"));
        int[] intentos = {0};
        sjo.iniciar("SJO", mensaje -> {
            intentos[0]++;
            if (intentos[0] == 1) {
                throw new IllegalStateException("falla simulada");
            }
        });
        Mensaje m = Mensaje.liberar("LIB", "SJO", "PED-1");
        try {
            red.inyectar("SJO", m);
        } catch (IllegalStateException esperado) {
            // el primer intento falla y no se anota como procesado
        }
        red.inyectar("SJO", m);
        red.inyectar("SJO", m);
        assertEquals(2, intentos[0]);
    }
}

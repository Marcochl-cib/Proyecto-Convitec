package convitec.mensajeria;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import org.junit.jupiter.api.Test;

/** Las salidas de distribución son a las 11:00 a. m. y a las 3:00 p. m., hora de Costa Rica. */
class NodoSedeSalidasTest {

    private static final ZoneId CR = ZoneId.of("America/Costa_Rica");

    private static ZonedDateTime hora(int anio, int mes, int dia, int h, int min, int seg) {
        return ZonedDateTime.of(anio, mes, dia, h, min, seg, 0, CR);
    }

    @Test
    void antesDeLasOnceLaSalidaEsLaDeLaManana() {
        assertEquals(hora(2026, 12, 2, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 8, 30, 0)));
        assertEquals(hora(2026, 12, 2, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 10, 59, 59)));
        assertEquals(hora(2026, 12, 2, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 0, 0, 0)));
    }

    @Test
    void entreLasOnceYLasTresLaSalidaEsLaDeLaTarde() {
        assertEquals(hora(2026, 12, 2, 15, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 11, 0, 1)));
        assertEquals(hora(2026, 12, 2, 15, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 14, 59, 59)));
    }

    @Test
    void justoEnLaHoraDeSalidaSeProgramaLaSiguiente() {
        assertEquals(hora(2026, 12, 2, 15, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 11, 0, 0)));
        assertEquals(hora(2026, 12, 3, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 15, 0, 0)));
    }

    @Test
    void despuesDeLasTresLaSalidaEsManana() {
        assertEquals(hora(2026, 12, 3, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 15, 0, 1)));
        assertEquals(hora(2026, 12, 3, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 23, 59, 59)));
    }

    @Test
    void cruzaElFinDeMesYDeAnio() {
        assertEquals(hora(2027, 1, 1, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 12, 31, 16, 0, 0)));
        assertEquals(hora(2026, 3, 1, 11, 0, 0), NodoSede.proximaSalida(hora(2026, 2, 28, 20, 0, 0)));
    }

    @Test
    void lasSalidasDeUnDiaCompletoSonDosYSeRepitenCadaDia() {
        ZonedDateTime actual = hora(2026, 12, 2, 0, 0, 0);
        int[] horas = {11, 15, 11, 15};
        int[] dias = {2, 2, 3, 3};
        for (int i = 0; i < horas.length; i++) {
            actual = NodoSede.proximaSalida(actual);
            assertEquals(hora(2026, 12, dias[i], horas[i], 0, 0), actual);
        }
    }

    @Test
    void conHorasPersonalizadasEligeLaMasCercanaHaciaAdelante() {
        LocalTime[] salidas = {LocalTime.of(14, 40), LocalTime.of(14, 35)};
        assertEquals(hora(2026, 12, 2, 14, 35, 0),
                NodoSede.proximaSalida(hora(2026, 12, 2, 14, 30, 0), salidas));
        assertEquals(hora(2026, 12, 2, 14, 40, 0),
                NodoSede.proximaSalida(hora(2026, 12, 2, 14, 35, 0), salidas));
        assertEquals(hora(2026, 12, 3, 14, 35, 0),
                NodoSede.proximaSalida(hora(2026, 12, 2, 14, 40, 30), salidas));
    }

    @Test
    void conUnaSolaHoraSeRepiteCadaDia() {
        LocalTime[] salidas = {LocalTime.of(9, 5)};
        assertEquals(hora(2026, 12, 2, 9, 5, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 9, 4, 59), salidas));
        assertEquals(hora(2026, 12, 3, 9, 5, 0), NodoSede.proximaSalida(hora(2026, 12, 2, 9, 5, 0), salidas));
    }
}

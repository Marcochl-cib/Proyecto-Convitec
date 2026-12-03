package convitec.mensajeria;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class ConfiguracionSedeTest {

    @Test
    void usaValoresPorDefectoSoloConLaSede() {
        ConfiguracionSede c = ConfiguracionSede.leer(new String[] {"--sede", "SJO"});
        assertEquals("SJO", c.sede());
        assertArrayEquals(new String[] {"LIB", "ALA", "SJO", "LIM"}, c.sedes());
        assertEquals("localhost", c.rabbitHost());
        assertEquals(5672, c.rabbitPuerto());
        assertEquals(Path.of("datos/SJO"), c.carpetaDatos());
        assertEquals(5000, c.timeoutMs());
        assertArrayEquals(new LocalTime[] {LocalTime.of(11, 0), LocalTime.of(15, 0)}, c.salidas());
    }

    @Test
    void aceptaHorasDeSalidaPersonalizadas() {
        ConfiguracionSede c = ConfiguracionSede.leer(new String[] {"--sede", "SJO", "--salidas", "14:35, 9:05"});
        assertArrayEquals(new LocalTime[] {LocalTime.of(14, 35), LocalTime.of(9, 5)}, c.salidas());
    }

    @Test
    void rechazaHorasDeSalidaInvalidas() {
        for (String mala : new String[] {"25:00", "10:60", "abc", "10", "10:5:3", "", "11:00,", "-1:30"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> ConfiguracionSede.leer(new String[] {"--sede", "SJO", "--salidas", mala}));
        }
    }

    @Test
    void aceptaTodasLasOpciones() {
        ConfiguracionSede c = ConfiguracionSede.leer(new String[] {"--sede", "LIB", "--sedes", "LIB, ALA ,SJO,LIM",
            "--rabbit-host", "192.168.0.10", "--rabbit-puerto", "5673", "--usuario", "u", "--clave", "c",
            "--datos", "mis-datos", "--semilla", "semilla.json", "--timeout", "250"});
        assertEquals("192.168.0.10", c.rabbitHost());
        assertEquals(5673, c.rabbitPuerto());
        assertEquals("u", c.usuario());
        assertEquals("c", c.clave());
        assertEquals(Path.of("mis-datos"), c.carpetaDatos());
        assertEquals(Path.of("semilla.json"), c.semilla());
        assertEquals(250, c.timeoutMs());
        assertArrayEquals(new String[] {"LIB", "ALA", "SJO", "LIM"}, c.sedes());
    }

    @Test
    void rechazaArgumentosInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionSede.leer(new String[0]));
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionSede.leer(new String[] {"--sede"}));
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionSede.leer(new String[] {"--sede", "CAR"}));
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionSede.leer(new String[] {"--volar", "x"}));
        assertThrows(IllegalArgumentException.class,
                () -> ConfiguracionSede.leer(new String[] {"--sede", "SJO", "--rabbit-puerto", "abc"}));
        assertThrows(IllegalArgumentException.class,
                () -> ConfiguracionSede.leer(new String[] {"--sede", "SJO", "--rabbit-puerto", "70000"}));
        assertThrows(IllegalArgumentException.class,
                () -> ConfiguracionSede.leer(new String[] {"--sede", "SJO", "--timeout", "0"}));
        assertThrows(IllegalArgumentException.class,
                () -> ConfiguracionSede.leer(new String[] {"--sede", "SJO", "--sedes", "LIB,,SJO"}));
    }
}

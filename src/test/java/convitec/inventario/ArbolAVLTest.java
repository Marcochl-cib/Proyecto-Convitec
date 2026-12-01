package convitec.inventario;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class ArbolAVLTest {

    private static String codigo(int numero) {
        return String.format("P%04d", numero);
    }

    @Test
    void arbolVacio() {
        ArbolAVL<String> arbol = new ArbolAVL<>();
        assertTrue(arbol.estaVacio());
        assertEquals(0, arbol.altura());
        assertNull(arbol.buscar("X"));
        assertNull(arbol.eliminar("X"));
        assertEquals(0, arbol.enOrden(new String[0]).length);
    }

    @Test
    void insertaYBusca() {
        ArbolAVL<String> arbol = new ArbolAVL<>();
        arbol.insertar("B", "beta");
        arbol.insertar("A", "alfa");
        arbol.insertar("C", "gama");
        assertEquals("alfa", arbol.buscar("A"));
        assertEquals("gama", arbol.buscar("C"));
        assertNull(arbol.buscar("D"));
        assertEquals(3, arbol.tamano());
    }

    @Test
    void rechazaDuplicadosSinModificarElArbol() {
        ArbolAVL<String> arbol = new ArbolAVL<>();
        arbol.insertar("A", "original");
        assertThrows(IllegalArgumentException.class, () -> arbol.insertar("A", "otro"));
        assertEquals("original", arbol.buscar("A"));
        assertEquals(1, arbol.tamano());
        assertTrue(arbol.cumpleInvariantes());
    }

    @Test
    void rechazaNulos() {
        ArbolAVL<String> arbol = new ArbolAVL<>();
        assertThrows(IllegalArgumentException.class, () -> arbol.insertar(null, "x"));
        assertThrows(IllegalArgumentException.class, () -> arbol.insertar("A", null));
        assertThrows(IllegalArgumentException.class, () -> arbol.buscar(null));
    }

    @Test
    void insercionesOrdenadasMantienenAlturaLogaritmica() {
        ArbolAVL<Integer> arbol = new ArbolAVL<>();
        int cantidad = 1000;
        for (int i = 1; i <= cantidad; i++) {
            arbol.insertar(codigo(i), i);
        }
        // Un BST simple tendría altura 1000; un AVL nunca supera 1.44·log2(n+2).
        assertTrue(arbol.altura() <= 1.44 * Math.log(cantidad + 2) / Math.log(2));
        assertTrue(arbol.cumpleInvariantes());
        Integer[] valores = arbol.enOrden(new Integer[arbol.tamano()]);
        for (int i = 0; i < cantidad; i++) {
            assertEquals(i + 1, valores[i]);
        }
    }

    @Test
    void eliminaHojaNodoConUnHijoYNodoConDosHijos() {
        ArbolAVL<String> arbol = new ArbolAVL<>();
        for (String clave : new String[] {"M", "F", "T", "C", "H", "W", "A"}) {
            arbol.insertar(clave, clave);
        }
        assertEquals("W", arbol.eliminar("W")); // hoja
        assertEquals("C", arbol.eliminar("C")); // un hijo (A)
        assertEquals("M", arbol.eliminar("M")); // dos hijos (raíz)
        assertTrue(arbol.cumpleInvariantes());
        assertArrayEquals(new String[] {"A", "F", "H", "T"}, arbol.enOrden(new String[arbol.tamano()]));
    }

    @Test
    void operacionesAleatoriasConservanInvariantes() {
        ArbolAVL<Integer> arbol = new ArbolAVL<>();
        boolean[] presentes = new boolean[500];
        Random aleatorio = new Random(42);
        for (int paso = 0; paso < 5000; paso++) {
            int numero = aleatorio.nextInt(presentes.length);
            if (presentes[numero]) {
                assertEquals(numero, arbol.eliminar(codigo(numero)));
            } else {
                arbol.insertar(codigo(numero), numero);
            }
            presentes[numero] = !presentes[numero];
        }
        assertTrue(arbol.cumpleInvariantes());
        for (int numero = 0; numero < presentes.length; numero++) {
            assertEquals(presentes[numero], arbol.contiene(codigo(numero)));
        }
    }

    @Test
    void enOrdenRechazaDestinoPequeno() {
        ArbolAVL<String> arbol = new ArbolAVL<>();
        arbol.insertar("A", "a");
        arbol.insertar("B", "b");
        assertThrows(IllegalArgumentException.class, () -> arbol.enOrden(new String[1]));
        assertFalse(arbol.estaVacio());
    }
}

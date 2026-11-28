package convitec.inventario;

/**
 * Árbol AVL con claves de texto. Garantiza altura O(log n), por lo que buscar,
 * insertar y eliminar cuestan O(log n) en el peor caso, incluso si las claves
 * llegan ordenadas (caso típico de códigos de producto consecutivos).
 */
public final class ArbolAVL<V> {

    private static final class Nodo<V> {
        private String clave;
        private V valor;
        private Nodo<V> izquierdo;
        private Nodo<V> derecho;
        private int altura = 1;

        private Nodo(String clave, V valor) {
            this.clave = clave;
            this.valor = valor;
        }
    }

    private Nodo<V> raiz;
    private int tamano;

    public int tamano() {
        return tamano;
    }

    public boolean estaVacio() {
        return tamano == 0;
    }

    public int altura() {
        return altura(raiz);
    }

    /** Devuelve el valor asociado a la clave, o null si no existe. */
    public V buscar(String clave) {
        exigirClave(clave);
        Nodo<V> actual = raiz;
        while (actual != null) {
            int comparacion = clave.compareTo(actual.clave);
            if (comparacion == 0) {
                return actual.valor;
            }
            actual = comparacion < 0 ? actual.izquierdo : actual.derecho;
        }
        return null;
    }

    public boolean contiene(String clave) {
        return buscar(clave) != null;
    }

    /** Inserta un par nuevo. Rechaza claves duplicadas sin modificar el árbol. */
    public void insertar(String clave, V valor) {
        exigirClave(clave);
        if (valor == null) {
            throw new IllegalArgumentException("El valor no puede ser nulo");
        }
        raiz = insertar(raiz, clave, valor);
        tamano++;
    }

    private Nodo<V> insertar(Nodo<V> nodo, String clave, V valor) {
        if (nodo == null) {
            return new Nodo<>(clave, valor);
        }
        int comparacion = clave.compareTo(nodo.clave);
        if (comparacion == 0) {
            throw new IllegalArgumentException("Clave duplicada: " + clave);
        }
        if (comparacion < 0) {
            nodo.izquierdo = insertar(nodo.izquierdo, clave, valor);
        } else {
            nodo.derecho = insertar(nodo.derecho, clave, valor);
        }
        return balancear(nodo);
    }

    /** Elimina la clave y devuelve su valor, o null si no existía. */
    public V eliminar(String clave) {
        V valor = buscar(clave);
        if (valor != null) {
            raiz = eliminar(raiz, clave);
            tamano--;
        }
        return valor;
    }

    private Nodo<V> eliminar(Nodo<V> nodo, String clave) {
        int comparacion = clave.compareTo(nodo.clave);
        if (comparacion < 0) {
            nodo.izquierdo = eliminar(nodo.izquierdo, clave);
        } else if (comparacion > 0) {
            nodo.derecho = eliminar(nodo.derecho, clave);
        } else if (nodo.izquierdo == null || nodo.derecho == null) {
            return nodo.izquierdo != null ? nodo.izquierdo : nodo.derecho;
        } else {
            Nodo<V> sucesor = nodo.derecho;
            while (sucesor.izquierdo != null) {
                sucesor = sucesor.izquierdo;
            }
            nodo.clave = sucesor.clave;
            nodo.valor = sucesor.valor;
            nodo.derecho = eliminar(nodo.derecho, sucesor.clave);
        }
        return balancear(nodo);
    }

    /**
     * Copia los valores en orden ascendente de clave dentro de {@code destino}
     * (de tamaño al menos {@link #tamano()}) y lo devuelve. O(n), sin ordenar.
     */
    public V[] enOrden(V[] destino) {
        if (destino.length < tamano) {
            throw new IllegalArgumentException("El arreglo destino es más pequeño que el árbol");
        }
        llenarEnOrden(raiz, destino, 0);
        return destino;
    }

    private int llenarEnOrden(Nodo<V> nodo, V[] destino, int posicion) {
        if (nodo == null) {
            return posicion;
        }
        posicion = llenarEnOrden(nodo.izquierdo, destino, posicion);
        destino[posicion++] = nodo.valor;
        return llenarEnOrden(nodo.derecho, destino, posicion);
    }

    private Nodo<V> balancear(Nodo<V> nodo) {
        actualizarAltura(nodo);
        int factor = altura(nodo.izquierdo) - altura(nodo.derecho);
        if (factor > 1) {
            if (altura(nodo.izquierdo.izquierdo) < altura(nodo.izquierdo.derecho)) {
                nodo.izquierdo = rotarIzquierda(nodo.izquierdo);
            }
            return rotarDerecha(nodo);
        }
        if (factor < -1) {
            if (altura(nodo.derecho.derecho) < altura(nodo.derecho.izquierdo)) {
                nodo.derecho = rotarDerecha(nodo.derecho);
            }
            return rotarIzquierda(nodo);
        }
        return nodo;
    }

    private Nodo<V> rotarDerecha(Nodo<V> nodo) {
        Nodo<V> nuevaRaiz = nodo.izquierdo;
        nodo.izquierdo = nuevaRaiz.derecho;
        nuevaRaiz.derecho = nodo;
        actualizarAltura(nodo);
        actualizarAltura(nuevaRaiz);
        return nuevaRaiz;
    }

    private Nodo<V> rotarIzquierda(Nodo<V> nodo) {
        Nodo<V> nuevaRaiz = nodo.derecho;
        nodo.derecho = nuevaRaiz.izquierdo;
        nuevaRaiz.izquierdo = nodo;
        actualizarAltura(nodo);
        actualizarAltura(nuevaRaiz);
        return nuevaRaiz;
    }

    private void actualizarAltura(Nodo<V> nodo) {
        nodo.altura = 1 + Math.max(altura(nodo.izquierdo), altura(nodo.derecho));
    }

    private static int altura(Nodo<?> nodo) {
        return nodo == null ? 0 : nodo.altura;
    }

    private static void exigirClave(String clave) {
        if (clave == null) {
            throw new IllegalArgumentException("La clave no puede ser nula");
        }
    }

    /** Verifica orden, alturas y balance de todo el árbol; usado por las pruebas. */
    boolean cumpleInvariantes() {
        return verificar(raiz, null, null) >= 0 && contar(raiz) == tamano;
    }

    private static int verificar(Nodo<?> nodo, String minimo, String maximo) {
        if (nodo == null) {
            return 0;
        }
        if ((minimo != null && nodo.clave.compareTo(minimo) <= 0)
                || (maximo != null && nodo.clave.compareTo(maximo) >= 0)) {
            return -1;
        }
        int izquierda = verificar(nodo.izquierdo, minimo, nodo.clave);
        int derecha = verificar(nodo.derecho, nodo.clave, maximo);
        if (izquierda < 0 || derecha < 0 || Math.abs(izquierda - derecha) > 1
                || nodo.altura != 1 + Math.max(izquierda, derecha)) {
            return -1;
        }
        return nodo.altura;
    }

    private static int contar(Nodo<?> nodo) {
        return nodo == null ? 0 : 1 + contar(nodo.izquierdo) + contar(nodo.derecho);
    }
}

package convitec.pedidos;

import convitec.distribucion.GrafoDistribucion;

public final class ValidadorRutaGrafo implements ValidadorRuta {
    private final GrafoDistribucion grafo;

    public ValidadorRutaGrafo(GrafoDistribucion grafo) {
        this.grafo = grafo;
    }

    @Override
    public boolean esAlcanzable(String codigoSede, String destino) {
        return grafo.esAlcanzable(codigoSede, destino);
    }
}

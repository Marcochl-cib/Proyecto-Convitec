package convitec.inventario;

/** Producto del catálogo global de ConviTEC. El precio está en colones enteros. */
public record Producto(String codigo, String nombre, String descripcion, String categoria, long precio) {

    public Producto {
        codigo = exigirTexto(codigo, "código");
        nombre = exigirTexto(nombre, "nombre");
        descripcion = descripcion == null ? "" : descripcion.strip();
        categoria = exigirTexto(categoria, "categoría");
        if (precio <= 0) {
            throw new IllegalArgumentException("El precio de " + codigo + " debe ser positivo");
        }
    }

    private static String exigirTexto(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException("El " + campo + " del producto es obligatorio");
        }
        return valor.strip();
    }
}

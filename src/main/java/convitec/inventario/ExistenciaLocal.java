package convitec.inventario;

/** Fotografía inmutable del inventario local de un producto. disponible = existencias - reservado. */
public record ExistenciaLocal(Producto producto, int existencias, int reservado, int disponible) {
}

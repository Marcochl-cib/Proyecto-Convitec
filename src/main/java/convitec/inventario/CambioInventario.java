package convitec.inventario;

/**
 * Se invoca después de guardar cada cambio que altera la disponibilidad local de un
 * producto. Mensajería (persona 2) lo implementa para publicar la sincronización a las
 * demás sedes, que la aplican con {@link Inventario#aplicarCambioRemoto}. No debe lanzar
 * excepciones: el cambio local ya quedó guardado.
 */
@FunctionalInterface
public interface CambioInventario {
    void disponibleCambio(String sede, Producto producto, int disponible);
}

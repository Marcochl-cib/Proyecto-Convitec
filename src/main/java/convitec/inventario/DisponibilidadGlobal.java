package convitec.inventario;

/**
 * Disponibilidad de un producto en todas las sedes. {@code porSede[i]} corresponde a
 * {@code sedes[i]}; en la sede local es su disponible real, en las demás la última
 * cantidad sincronizada por mensajes.
 */
public record DisponibilidadGlobal(Producto producto, String[] sedes, int[] porSede) {

    public DisponibilidadGlobal {
        sedes = sedes.clone();
        porSede = porSede.clone();
    }

    @Override
    public String[] sedes() {
        return sedes.clone();
    }

    @Override
    public int[] porSede() {
        return porSede.clone();
    }

    /** Disponible en una sede, o 0 si la sede no existe. */
    public int disponibleEn(String sede) {
        for (int i = 0; i < sedes.length; i++) {
            if (sedes[i].equals(sede)) {
                return porSede[i];
            }
        }
        return 0;
    }

    public long total() {
        long total = 0;
        for (int cantidad : porSede) {
            total += cantidad;
        }
        return total;
    }
}

# Diagrama de clases del sistema ConviTEC

Vista completa de una sede: inventario, mensajería, pedidos, distribución, ventas y web.
Cada módulo tiene además su diagrama detallado en el README.

```mermaid
classDiagram
    direction LR

    %% ---------- Arranque ----------
    class NodoSede {
        +main(args)
        -proximaSalida(ahora) ZonedDateTime
        -programarSalida(programador, pedidos, grafo)
    }
    class ConsolaSede
    class ConfiguracionSede {
        +leer(args) ConfiguracionSede
    }

    %% ---------- Inventario ----------
    class Inventario {
        +reservar(idPedido, codigos, cantidades) boolean
        +confirmarReserva(idPedido) boolean
        +liberarReserva(idPedido) boolean
        +consultarLocal() ExistenciaLocal[]
        +consultarGlobal() DisponibilidadGlobal[]
        +aplicarCambioRemoto(sede, producto, disponible)
    }
    class ArbolAVL~V~ {
        +insertar(clave, valor)
        +buscar(clave) V
        +eliminar(clave) V
        +enOrden(destino) V[]
    }
    class Producto {
        <<record>>
        codigo, nombre, descripcion, categoria, precio
    }
    class CambioInventario {
        <<interface>>
    }
    class PersistenciaInventario
    class Json

    %% ---------- Mensajería ----------
    class ServicioMensajeria {
        +iniciar()
        +reservarEn(sede, idPedido, codigos, cantidades) boolean
        +confirmarEn(sede, idPedido) boolean
        +liberarEn(sede, idPedido) boolean
        +cerrar()
    }
    class Transporte {
        <<interface>>
        +enviar(sedeDestino, mensaje)
        +difundir(mensaje)
    }
    class TransporteRabbitMQ
    class RedMemoria
    class TransporteSinDuplicados
    class Mensaje {
        <<record>>
    }

    %% ---------- Pedidos ----------
    class GestorPedidos {
        +registrarPedido(destino, codigos, cantidades) ResultadoPedido
        +marcarEntregado(id, minutos) Pedido
        +historial() Pedido[]
        +pendientes() Pedido[]
        +entregados() Pedido[]
        +destinosPendientes() String[]
        +pendientesHacia(destino) Pedido[]
    }
    class Pedido {
        +id() String
        +estado() EstadoPedido
        +monto() long
        +minutosTraslado() long
        +rendimiento() double
    }
    class LineaPedido {
        <<record>>
        codigo, nombre, cantidad, precioUnitario, sedeProveedora
    }
    class EstadoPedido {
        <<enumeration>>
        EN_PROCESO
        PENDIENTE
        ENTREGADO
        RECHAZADO
    }
    class ResultadoPedido {
        <<record>>
    }
    class PersistenciaPedidos
    class ValidadorRuta {
        <<interface>>
        +esAlcanzable(codigoSede, destino) boolean
    }
    class ValidadorRutaGrafo
    class ValidadorRutaPendiente

    %% ---------- Distribución ----------
    class GrafoDistribucion {
        +cargar(archivo) GrafoDistribucion
        +esAlcanzable(origen, destino) boolean
        +caminoMinimo(origen, destino) Camino
        +planificar(sede, destinosPendientes) Recorrido
    }
    class Recorrido {
        <<record>>
        tramos, destinosInalcanzables, minutosTotales
    }
    class Camino {
        <<record>>
        ubicaciones, minutos
    }

    %% ---------- Ventas ----------
    class EstadisticasVentas {
        +ingresosTotales(entregados) long
        +unidadesTotales(entregados) long
        +productoEstrella(entregados) ProductoEstrella
        +peoresPedidos(entregados, cantidad) Pedido[]
    }
    class ProductoEstrella {
        <<record>>
        codigo, nombre, unidades, ingresos
    }

    %% ---------- Web ----------
    class ServidorWeb {
        +iniciar(puerto, sede, inventario, pedidos, grafo) HttpServer
        +procesarEntregas(pedidos, grafo) String
    }
    class WebPedidos {
        +registrar(servidor, pedidos, grafo)
    }
    class WebVentas {
        +registrar(servidor, pedidos)
    }

    %% ---------- Relaciones ----------
    NodoSede --> ConfiguracionSede : lee
    NodoSede --> Inventario : crea
    NodoSede --> ServicioMensajeria : crea
    NodoSede --> GestorPedidos : crea
    NodoSede --> GrafoDistribucion : carga rutas.json
    NodoSede --> ServidorWeb : inicia
    NodoSede --> ConsolaSede : ejecuta
    NodoSede ..> ServidorWeb : salidas de las 11 a. m. y 3 p. m.

    Inventario --> ArbolAVL : catálogo y reservas
    Inventario ..> Producto
    Inventario --> CambioInventario : avisa cambios
    Inventario --> PersistenciaInventario
    PersistenciaInventario --> Json

    ServicioMensajeria --> Transporte
    ServicioMensajeria --> Inventario
    ServicioMensajeria ..> Mensaje
    Transporte <|.. TransporteRabbitMQ
    Transporte <|.. RedMemoria : pruebas
    Transporte <|.. TransporteSinDuplicados
    TransporteSinDuplicados o--> Transporte : decora
    ServicioMensajeria ..> CambioInventario : se registra como oyente

    GestorPedidos --> Inventario
    GestorPedidos --> ServicioMensajeria
    GestorPedidos --> ValidadorRuta
    GestorPedidos --> ArbolAVL : historial y pendientes
    GestorPedidos --> PersistenciaPedidos
    GestorPedidos ..> ResultadoPedido
    GestorPedidos "1" o-- "*" Pedido
    Pedido "1" *-- "1..*" LineaPedido
    Pedido --> EstadoPedido
    ResultadoPedido --> Pedido
    PersistenciaPedidos --> Json
    ValidadorRuta <|.. ValidadorRutaGrafo
    ValidadorRuta <|.. ValidadorRutaPendiente
    ValidadorRutaGrafo --> GrafoDistribucion

    GrafoDistribucion ..> Recorrido
    Recorrido "1" *-- "*" Camino

    EstadisticasVentas ..> Pedido : lee entregados
    EstadisticasVentas --> ArbolAVL : acumula por producto
    EstadisticasVentas ..> ProductoEstrella

    ServidorWeb --> Inventario
    ServidorWeb --> GestorPedidos
    ServidorWeb --> GrafoDistribucion
    ServidorWeb ..> WebPedidos : registra
    ServidorWeb ..> WebVentas : registra
    WebPedidos --> GestorPedidos
    WebVentas --> GestorPedidos
    WebVentas --> EstadisticasVentas
    ConsolaSede --> ServicioMensajeria
    ConsolaSede --> Inventario
    ConsolaSede --> GestorPedidos
    ConsolaSede --> GrafoDistribucion
```

## Lectura rápida

- **Flujo de un pedido:** `ServidorWeb` / `WebPedidos` → `GestorPedidos` → `ValidadorRuta` (grafo) → `Inventario` local y `ServicioMensajeria` hacia las otras sedes (reservar, confirmar o liberar).
- **Flujo de una entrega:** `NodoSede` (11:00 y 15:00) o el botón de Entregas → `ServidorWeb.procesarEntregas` → `GrafoDistribucion.planificar` (Dijkstra) → `GestorPedidos.marcarEntregado`.
- **Ventas:** `WebVentas` toma `GestorPedidos.entregados()` y delega los cálculos en `EstadisticasVentas`.
- **Patrones:** Strategy (`Transporte`, `ValidadorRuta`), Decorator (`TransporteSinDuplicados`), Observer (`CambioInventario`).

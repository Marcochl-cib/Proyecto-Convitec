# Proyecto-Convitec
ConviTEC es un proyecto en Java que simula cuatro tiendas de conveniencia con inventario distribuido, gestión de pedidos y planificación de rutas de entrega mediante el algoritmo de Dijkstra.

## Requisitos

- JDK 17 o superior
- Maven 3.9 o superior

## Compilar y probar

```bash
mvn test        # compila y ejecuta todas las pruebas JUnit
mvn package     # genera target/convitec-0.1.0.jar
```

## Estructura

```
pom.xml                          dependencias compartidas del equipo
src/main/java/convitec/inventario/   catálogo e inventario de una sede
src/test/java/convitec/inventario/   pruebas JUnit 5
datos/productos-semilla.json     catálogo inicial de productos
datos/<SEDE>/                    archivos locales de cada sede (no se versionan)
docs/catalogo-avl.md             justificación del árbol AVL
ConviTEC-Distribucion/           grafo de rutas y Dijkstra
```

## Módulo de catálogo e inventario (`convitec.inventario`)

La documentación completa del módulo (diseño, persistencia, guía de integración y pruebas) está en [docs/modulo-catalogo-inventario.md](docs/modulo-catalogo-inventario.md).

Cada sede crea un `Inventario`. El catálogo es un **árbol AVL** indexado por código de producto; [docs/catalogo-avl.md](docs/catalogo-avl.md) explica la elección. Cada nodo guarda el producto y su disponibilidad en todas las sedes, así que las consultas local y global son una sola búsqueda O(log n).

```java
String[] sedes = {"LIB", "ALA", "SJO", "LIM"};   // pueden cambiar en la defensa
Inventario inventario = new Inventario(sedes, "SJO", Path.of("datos", "SJO"));
inventario.importarProductos(Path.of("datos", "productos-semilla.json")); // solo agrega los que falten
```

### API para el equipo

| Método | Uso |
|---|---|
| `agregarProducto(Producto)` | Registra un producto nuevo (rechaza duplicados) |
| `buscarProducto(codigo)` | Producto o `null` |
| `entradaExistencias(codigo, cantidad)` | Incorpora unidades nuevas |
| `descontarExistencias(codigo, cantidad)` | Descuenta una venta directa |
| `disponibleLocal(codigo)` | Existencias menos lo reservado |
| `consultarLocal()` | `ExistenciaLocal[]` ordenado por código (vista de inventario local) |
| `consultarGlobal()` | `DisponibilidadGlobal[]` con la disponibilidad por sede (vista de catálogo global) |
| `disponibilidadGlobal(codigo)` | Qué sedes pueden surtir un producto |
| `reservar(idPedido, codigos[], cantidades[])` | Aparta unidades, todo o nada; `false` si no alcanza |
| `confirmarReserva(idPedido)` | Convierte la reserva en venta (descuenta existencias) |
| `liberarReserva(idPedido)` | Devuelve las unidades al cancelar el pedido |
| `setOyente(CambioInventario)` | Mensajería recibe cada cambio local para publicarlo |
| `aplicarCambioRemoto(sede, producto, disponible)` | Aplica la sincronización recibida de otra sede |
| `publicarInventarioLocal()` | Reenvía todo el inventario (al iniciar o cuando se une una sede) |

Comportamiento garantizado:
- **Reservas idempotentes.** Repetir `reservar` con el mismo pedido y el mismo contenido no hace nada. `confirmarReserva` y `liberarReserva` devuelven `false` si la reserva ya no existe. Esto tolera mensajes duplicados.
- **Persistencia inmediata y atómica.** Si el guardado falla, el cambio se revierte en memoria y se lanza `UncheckedIOException`. Al reiniciar se reconstruyen el AVL, las existencias y las reservas, y los archivos inconsistentes se rechazan con un mensaje claro.
- **Errores de entrada.** Un código inexistente, una cantidad menor o igual a 0 o una sede desconocida lanzan `IllegalArgumentException`. Existencias insuficientes en un descuento lanzan `IllegalStateException`.
- **Concurrencia.** Todos los métodos públicos son `synchronized`, así que la web y el consumidor de RabbitMQ pueden llamarlos a la vez.

### Integración con mensajería (persona 2)

```java
inventario.setOyente((sede, producto, disponible) -> publicarSincronizacion(sede, producto, disponible));
// al recibir un mensaje de sincronización de otra sede:
inventario.aplicarCambioRemoto(sedeOrigen, producto, disponible);
```

### Diagrama de clases

```mermaid
classDiagram
    class Inventario {
        -String[] sedes
        -ArbolAVL~Entrada~ catalogo
        -ArbolAVL~Reserva~ reservas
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
        +disponibleCambio(sede, producto, disponible)
    }
    Inventario --> ArbolAVL : catálogo y reservas
    Inventario --> PersistenciaInventario : guarda / carga
    PersistenciaInventario --> Json
    Inventario ..> Producto
    Inventario ..> ExistenciaLocal
    Inventario ..> DisponibilidadGlobal
    Inventario --> CambioInventario : avisa cambios
```

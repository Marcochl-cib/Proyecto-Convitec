# Catálogo local: elección de la estructura jerárquica

## Requerimiento

El enunciado (requerimiento no funcional 7) pide una estructura jerárquica para el catálogo de cada sede que permita consultas rápidas, y que la elección se justifique. El catálogo se usa así:

| Operación | Frecuencia | Quién la usa |
|---|---|---|
| Buscar un producto por código | Muy alta | Pedidos, reservas, mensajes de sincronización, ventas |
| Listar el catálogo ordenado | Alta | Vistas de inventario local y catálogo global |
| Insertar un producto | Baja | Semilla inicial, productos nuevos de otras sedes |
| Eliminar un producto | Muy baja | Mantenimiento |

Los códigos se asignan de forma consecutiva (`BEB-001`, `BEB-002`, …). Por eso las inserciones casi siempre llegan **ordenadas**.

## Alternativas evaluadas

### 1. Árbol binario de búsqueda (ABB) simple
```
BEB-001
   \
  BEB-002
     \
    BEB-003      altura = n
```
- Fácil de implementar.
- Con claves ordenadas degenera en una lista, y buscar cuesta **O(n)**. Ese es justamente nuestro caso típico.

### 2. Árbol B (orden m)
```
        [ BEB-003 | SNK-001 ]
       /         |          \
[BEB-001,002] [BEB-004..] [SNK-002..]
```
- Altura O(logₘ n), ideal cuando cada nodo es un bloque de **disco**.
- El catálogo vive en memoria y en archivos JSON pequeños, así que esa ventaja no aplica. Dividir y fusionar nodos agrega mucho código, y más casos especiales que probar y explicar.

### 3. Árbol AVL (elegido)
```
          BEB-004
         /       \
    BEB-002     SNK-001
    /    \      /    \
BEB-001 BEB-003 ...  ...    altura ≤ 1.44·log₂(n+2)
```
- Rebalancea con rotaciones después de cada inserción o eliminación, así que la altura queda **garantizada** en O(log n) aunque las claves lleguen ordenadas.
- Un recorrido en orden entrega el catálogo **ordenado por código en O(n)** sin usar ningún algoritmo de ordenamiento.

## Comparación

| Criterio | ABB simple | Árbol B | **AVL** |
|---|---|---|---|
| Buscar por código (peor caso) | O(n) | O(log n) | **O(log n)** |
| Insertar / eliminar (peor caso) | O(n) | O(log n) | **O(log n)** |
| Listar ordenado sin `sort()` | O(n) | O(n) | **O(n)** |
| Robusto con códigos consecutivos | No | Sí | **Sí** |
| Complejidad de implementación | Baja | Alta | Media |
| Aprovecha su diseño en nuestro contexto | — | No (pensado para disco) | **Sí** |

Con 1000 productos consecutivos, el ABB tendría altura 1000 y el AVL como máximo 14. Esto se verifica en `ArbolAVLTest.insercionesOrdenadasMantienenAlturaLogaritmica`.

## Decisiones complementarias

- **Un solo árbol para la vista local y la global.** Cada nodo guarda el producto y un arreglo con la disponibilidad en cada sede. Así, una sola búsqueda O(log n) responde "¿cuánto hay aquí?" y también "¿qué sedes pueden surtir este pedido?". Con un árbol por sede habría que hacer 4 búsquedas y repetir los datos del producto 4 veces.
- **Las reservas también usan el AVL**, con el id del pedido como clave. Confirmar o liberar un pedido cuesta O(log r).
- **Duplicados.** Insertar una clave existente lanza un error y no modifica el árbol.
- **Persistencia.** El árbol no se guarda como árbol. Se guarda como lista de productos en JSON y al iniciar se reconstruye con n inserciones, en O(n log n).

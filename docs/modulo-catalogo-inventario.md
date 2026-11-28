# Módulo 1: Catálogo e inventario

**Responsable:** persona 1 (Catálogo e inventario)
**Paquete:** `convitec.inventario`
**Rama:** `feature/catalogo-inventario` → `development`

Este documento explica qué se implementó, por qué y cómo lo usan los demás módulos. Sirve como guía para el equipo y como insumo para el README, el documento de diseño (DI1–DI4) y la defensa individual.

---

## 1. Alcance

Según la distribución de tareas, este módulo debe:

| Responsabilidad | Dónde quedó |
|---|---|
| Implementar y justificar el árbol propio del catálogo local | `ArbolAVL`, `docs/catalogo-avl.md` |
| Gestionar entradas y descuentos de existencias | `Inventario.entradaExistencias`, `descontarExistencias` |
| Operaciones de reserva local | `Inventario.reservar`, `confirmarReserva`, `liberarReserva` |
| Persistencia de productos e inventario | `PersistenciaInventario`, `Json` |
| Consultas local y global (junto con la persona 2) | `consultarLocal`, `consultarGlobal`, `disponibilidadGlobal`, `aplicarCambioRemoto`, `CambioInventario` |

**No** forma parte de este módulo, aunque se conecta con él:
- el envío de mensajes por RabbitMQ (persona 2)
- el registro de pedidos (persona 3)
- las rutas (persona 4)
- la interfaz web y las ventas (persona 5)

---

## 2. Requerimientos del enunciado que cubre

| Requerimiento | Cómo se cumple |
|---|---|
| RNF 6: estructuras propias, sin colecciones nativas | Árbol AVL propio; solo arreglos nativos. No se usa `List`, `Map` ni `Set`. |
| RNF 7: catálogo jerárquico con consultas rápidas, justificado | AVL por código: O(log n) garantizado. Ver `docs/catalogo-avl.md`. |
| RNF 9: sin métodos de ordenamiento del lenguaje | El catálogo sale ordenado del recorrido en orden del AVL, sin `sort()`. |
| RNF 11: colecciones vacías, inexistentes, duplicados | Validados y probados (sección 8). |
| RNF 14: una sede no toca los datos de otra | Las otras sedes solo llegan mediante `aplicarCambioRemoto`, llamado desde los mensajes. |
| RNF 15 y 16: persistencia y reconstrucción al iniciar | Archivos JSON por sede; al iniciar se reconstruyen el AVL y las reservas. |
| RNF 17: sin gestores de bases de datos | Solo archivos de texto. |
| RNF 18: manejo de entradas inválidas y errores | Excepciones con mensajes en español; si un guardado falla, el cambio se revierte. |
| RNF 19: pruebas de estructuras y persistencia | 39 pruebas JUnit 5, con casos normales y excepcionales. |
| Rúbrica "Gestión de productos e inventarios" (20 pts) | Puntos 1 a 3 completos. El punto 4 queda listo del lado del inventario y falta conectarlo a RabbitMQ (persona 2). |

---

## 3. Arquitectura del módulo

```
              Interfaz web (persona 5)        Pedidos (persona 3)
                        │                            │
                        ▼                            ▼
              ┌──────────────────────────────────────────────┐
              │                  Inventario                  │ ◄── aplicarCambioRemoto()
              │  ArbolAVL<Entrada>   catálogo (por código)   │      (mensajes de otras sedes)
              │  ArbolAVL<Reserva>   reservas (por pedido)   │
              └──────────────┬──────────────────────┬────────┘
                             │ guarda / carga       │ avisa cambios locales
                             ▼                      ▼
                  PersistenciaInventario     CambioInventario ──► RabbitMQ (persona 2)
                             │
                             ▼
                     datos/<SEDE>/productos.json
                     datos/<SEDE>/inventario.json
```

| Clase | Rol |
|---|---|
| `ArbolAVL<V>` | Árbol AVL genérico con claves de texto: `insertar`, `buscar`, `eliminar`, `enOrden`. |
| `Producto` | Record inmutable y validado: código, nombre, descripción, categoría, precio en colones (`long`). |
| `Inventario` | Fachada de la sede: catálogo, existencias, reservas, consultas, sincronización y persistencia. |
| `ExistenciaLocal` | Fila de la vista de inventario local: existencias, reservado, disponible. |
| `DisponibilidadGlobal` | Fila de la vista del catálogo global: disponibilidad de un producto en cada sede. |
| `CambioInventario` | Interfaz que la mensajería implementa para publicar cambios. |
| `PersistenciaInventario` | Lee y escribe los archivos de la sede con escritura atómica. |
| `Json` | Lector y escritor JSON propio para arreglos de objetos planos. |

`ExistenciaLocal` y `DisponibilidadGlobal` son **copias de solo lectura**: la interfaz web no puede modificar el inventario por accidente.

---

## 4. Estructuras de datos y decisiones de diseño

### 4.1 Árbol AVL para el catálogo
- La clave es el código del producto. Cada nodo guarda su altura y se rebalancea con rotaciones simples o dobles.
- Buscar, insertar y eliminar cuestan **O(log n) en el peor caso**, incluso con códigos consecutivos. Con esos códigos, un árbol binario de búsqueda simple degenera en una lista.
- El recorrido en orden llena un arreglo del tamaño exacto y entrega el catálogo **ordenado en O(n)** sin ordenar.
- Una clave duplicada lanza un error y el árbol no cambia.
- La comparación completa con el árbol binario simple y el árbol B está en `docs/catalogo-avl.md`. Sirve para las alternativas que pide el documento de diseño (DI2 y DI3).

### 4.2 Un solo árbol para la vista local y la global
Cada nodo (`Entrada`) guarda:
- `producto`
- `cantidades[]`, un valor por sede. En la posición de la sede local van sus **existencias físicas**; en las demás, la **última disponibilidad recibida** por mensajes.
- `reservado`, las unidades apartadas para pedidos, solo de la sede local.

`disponible local = existencias − reservado`

Con una sola búsqueda O(log n) se sabe cuánto hay en todas las sedes. Esto es lo que necesita pedidos para decidir qué sedes pueden surtir un producto.

### 4.3 Reservas
- Se guardan en otro `ArbolAVL`, con el id del pedido como clave.
- **Todo o nada.** Primero se suman los códigos repetidos del mismo pedido, después se valida cada línea y solo entonces se aplica. Si una línea no alcanza, se devuelve `false` y nada cambia, así que no hace falta deshacer.
- **Idempotentes.** Repetir la misma reserva no tiene efecto, y confirmar o liberar una reserva que ya no existe devuelve `false`. Así se toleran mensajes duplicados de RabbitMQ.
- Al confirmar, se descuentan las existencias. Al liberar, las unidades vuelven a estar disponibles.

### 4.4 Sedes configurables
Las sedes se pasan como arreglo (`{"LIB","ALA","SJO","LIM"}`) porque el enunciado dice que pueden variar en la defensa. Una sede duplicada, vacía o desconocida se rechaza.

### 4.5 Concurrencia
Todos los métodos públicos de `Inventario` son `synchronized`, porque una sede atiende al mismo tiempo la web y el consumidor de mensajes.

---

## 5. Persistencia

Cada sede usa su carpeta `datos/<SEDE>/`. Esa carpeta no se sube a git: son datos de ejecución.

**`productos.json`**: el catálogo.
```json
[
  {"codigo": "BEB-001", "nombre": "Agua Cristal 600 ml", "descripcion": "Agua purificada sin gas", "categoria": "Bebidas", "precio": 700}
]
```

**`inventario.json`**: las existencias por sede y las reservas, en un solo archivo.
```json
[
  {"tipo": "existencia", "codigo": "BEB-001", "sede": "SJO", "cantidad": 10},
  {"tipo": "existencia", "codigo": "BEB-001", "sede": "LIB", "cantidad": 4},
  {"tipo": "reserva", "pedido": "PED-1", "codigo": "BEB-001", "cantidad": 3}
]
```

Decisiones:
- **Existencias y reservas van en el mismo archivo.** Confirmar una reserva modifica ambas, así que queda en una sola escritura y no puede quedar a medias.
- **Escritura atómica.** Se escribe un archivo `.tmp` y luego se reemplaza el original con un move atómico. Un cierre inesperado nunca deja un archivo corrupto.
- **Guardado inmediato y reversible.** Cada cambio se guarda en el momento. Si el guardado falla, el cambio se deshace en memoria y se lanza `UncheckedIOException`, así que memoria y disco nunca divergen.
- **Reconstrucción al iniciar.** Se reinsertan los productos en el AVL, se cargan las existencias y se rehacen las reservas. Los datos inconsistentes se rechazan con un mensaje que indica el archivo y el registro: JSON mal formado, existencias de un producto inexistente, cantidades negativas o reservas mayores que las existencias.
- **El lector JSON es propio**: una sola pasada, sin expresiones regulares ni colecciones. Maneja escapes (`\"`, `\n`, `\uXXXX`) y rechaza campos repetidos.
- **Semilla.** `datos/productos-semilla.json` trae 15 productos. `importarProductos` agrega solo los que falten, así que se puede llamar en cada arranque.

---

## 6. API para el equipo

```java
String[] sedes = {"LIB", "ALA", "SJO", "LIM"};
Inventario inventario = new Inventario(sedes, "SJO", Path.of("datos", "SJO"));
inventario.importarProductos(Path.of("datos", "productos-semilla.json"));
```

| Método | Devuelve | Errores |
|---|---|---|
| `agregarProducto(Producto)` | – | Duplicado → `IllegalArgumentException` |
| `buscarProducto(codigo)` | `Producto` o `null` | – |
| `entradaExistencias(codigo, cantidad)` | – | Código inexistente, cantidad ≤ 0 o desbordamiento |
| `descontarExistencias(codigo, cantidad)` | – | No alcanza el disponible → `IllegalStateException` |
| `disponibleLocal(codigo)` | `int` | Código inexistente |
| `consultarLocal()` | `ExistenciaLocal[]` ordenado | – |
| `consultarGlobal()` | `DisponibilidadGlobal[]` ordenado | – |
| `disponibilidadGlobal(codigo)` | `DisponibilidadGlobal` o `null` | – |
| `reservar(idPedido, codigos[], cantidades[])` | `true` si se reservó, `false` si no alcanza | Líneas inválidas; el mismo pedido con otro contenido |
| `confirmarReserva(idPedido)` | `false` si no existía | – |
| `liberarReserva(idPedido)` | `false` si no existía | – |
| `tieneReserva(idPedido)` | `boolean` | – |
| `setOyente(CambioInventario)` | – | – |
| `aplicarCambioRemoto(sede, producto, disponible)` | – | Sede desconocida o disponible negativo |
| `publicarInventarioLocal()` | – | – |

---

## 7. Guía de integración por módulo

### Persona 2: mensajería entre sedes
1. Al iniciar la sede, registrar el publicador y enviar el inventario completo:
   ```java
   inventario.setOyente((sede, producto, disponible) -> publicarSincronizacion(sede, producto, disponible));
   inventario.publicarInventarioLocal();
   ```
2. Al recibir una **sincronización**, llamar `inventario.aplicarCambioRemoto(sedeOrigen, producto, disponible)`. Los mensajes de la propia sede se ignoran solos.
3. Al recibir una **solicitud de reserva**, llamar `inventario.reservar(idPedido, codigos, cantidades)` y responder con el booleano.
4. Al recibir una **confirmación** o una **liberación**, llamar `confirmarReserva` o `liberarReserva`.
5. El mensaje de sincronización debe llevar el producto completo (código, nombre, descripción, categoría y precio), porque la sede que lo recibe puede no conocerlo todavía.
6. **Pendiente:** si llega un "reservar" duplicado *después* de confirmar ese pedido, se volvería a reservar. Hay que descartar los mensajes repetidos por id.

### Persona 3: gestión de pedidos
Flujo sugerido para un pedido:
```
1. disponibilidadGlobal(codigo) → decidir qué sede surte cada producto
2. reservar(idPedido, ...) en cada sede proveedora (local directo, remotas por mensaje)
3. validar la ruta al destino (persona 4)
4a. ruta válida   → confirmarReserva(idPedido) en todas las sedes proveedoras
4b. ruta inválida / alguna reserva devolvió false → liberarReserva(idPedido) en todas
```
Usar el **mismo `idPedido`** en todas las sedes. Así las operaciones repetidas son seguras.

### Persona 5: interfaz web y ventas
- Vista "Inventario local": `consultarLocal()` devuelve código, nombre, precio, existencias, reservado y disponible.
- Vista "Catálogo global": `consultarGlobal()` con `sedes()` y `porSede()` para las columnas, y `total()`.
- Las ventas directas descuentan con `descontarExistencias`. Los pedidos entregados ya se descontaron al confirmar la reserva.

### Persona 4: distribución
No depende directamente de este módulo. Su `GrafoDistribucion` decide si una ruta es válida, y con eso pedidos confirma o libera.

---

## 8. Pruebas

Ejecutar con `mvn test`: 39 pruebas, todas pasan.

| Clase | Qué verifica |
|---|---|
| `ArbolAVLTest` (8) | árbol vacío, inserción y búsqueda, duplicados sin alterar el árbol, nulos, 1000 inserciones consecutivas con altura ≤ 1.44·log₂ n, eliminación de un nodo con 0, 1 y 2 hijos, 5000 operaciones aleatorias que conservan las invariantes |
| `InventarioTest` (9) | validación de sedes y productos, producto duplicado o inexistente, entrada y descuento, descuento mayor al disponible, cantidades inválidas, desbordamiento, consulta local ordenada |
| `ReservasTest` (7) | reservar aparta unidades, todo o nada, suma de códigos repetidos, confirmar descuenta, liberar devuelve, idempotencia, líneas inválidas |
| `PersistenciaInventarioTest` (8) | carpeta vacía, reinicio con catálogo, existencias y reservas (incluye comillas, saltos de línea y ñ), semilla importada una sola vez, JSON corrupto, datos inconsistentes, reversión si falla el guardado, formatos JSON inválidos |
| `InventarioGlobalTest` (7) | vista global local más remota, producto nuevo recibido de otra sede, sede propia o desconocida, avisos del oyente, publicación completa, **dos sedes sincronizándose por mensajes simulados**, copias remotas persistentes |

---

## 9. Complejidad

n = productos, k = líneas de un pedido, r = reservas activas.

| Operación | Costo |
|---|---|
| Buscar producto / disponible local / disponibilidad global | O(log n) |
| Agregar producto | O(log n), más guardar el catálogo en O(n) |
| Entrada o descuento de existencias | O(log n), más guardar en O(n + r) |
| Reservar | O(k² + k·log n). k es pequeño: suma de códigos repetidos sin colecciones |
| Confirmar o liberar | O(log r + k·log n) |
| Consulta local o global completa | O(n), ya ordenada |
| Cargar al iniciar | O(n log n + r) |

Guardar reescribe el archivo completo en cada cambio. Con decenas o cientos de productos toma milisegundos. Si el catálogo creciera mucho, convendría un registro de cambios que solo agregue al final.

---

## 10. Cómo ejecutar

```bash
mvn test       # compila y prueba
mvn package    # genera target/convitec-0.1.0.jar
```
Requiere JDK 17 o superior y Maven 3.9 o superior. El `pom.xml` es compartido: cada integrante agrega ahí sus dependencias (cliente de RabbitMQ, servidor web).

---

## 11. Pendientes y acuerdos con el equipo

- [ ] **Persona 2:** formato del mensaje de sincronización y descarte de mensajes duplicados por id de pedido.
- [ ] **Persona 3:** usar el mismo `idPedido` en todas las sedes y seguir el flujo de la sección 7.
- [ ] **Equipo:** mover `ConviTEC-Distribucion/` al layout de Maven (`src/main/java/...`) para compilar todo junto.
- [ ] **Equipo:** acordar los códigos finales de las sedes y si la semilla debe traer existencias iniciales por sede.
- [ ] **Documento de diseño:** reutilizar la comparación ABB / árbol B / AVL como una de las alternativas de solución (DI2 y DI3).

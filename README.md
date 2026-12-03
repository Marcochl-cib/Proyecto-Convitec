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
src/main/java/convitec/mensajeria/   mensajería entre sedes con RabbitMQ
src/main/java/convitec/pedidos/      registro de pedidos, pendientes e historial de una sede
src/main/java/convitec/distribucion/ grafo de rutas y Dijkstra
src/main/java/convitec/ventas/       estadísticas de ventas: producto estrella y peores pedidos
src/main/java/convitec/web/          servidor HTTP de la sede (pantallas + API JSON)
src/main/resources/web/          pantallas web (.html), estilos.css y comun.js
src/test/java/convitec/                pruebas JUnit 5
datos/productos-semilla.json     catálogo inicial de productos
datos/<SEDE>/                    archivos locales de cada sede (no se versionan)
docs/catalogo-avl.md             justificación del árbol AVL
docs/pedidos-pendientes.md       qué falta para integrar pedidos con rutas, web y main
docs/uml-sistema.md              diagrama de clases completo del sistema
docs/diseno-di1-di4.md           documento de diseño (atributo Diseño, DI1–DI4)
datos/rutas.json                 rutas de distribución (grafo)
```

## Módulo de catálogo e inventario (`convitec.inventario`)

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

### Integración con mensajería

Lo hace `ServicioMensajeria` (ver la sección siguiente): registra el oyente con `setOyente` y aplica los mensajes recibidos con `aplicarCambioRemoto`, `reservar`, `confirmarReserva` y `liberarReserva`.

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

## Módulo de mensajería entre sedes (`convitec.mensajeria`)

Las sedes no comparten memoria ni archivos: **solo se hablan por mensajes** a través de RabbitMQ. Cada sede decide sobre su propio inventario; las demás se lo piden por mensaje.

### Cómo funciona

- **Sincronización.** Cuando cambia la disponibilidad de un producto, la sede difunde un mensaje `SYNC` (con el producto completo) a todas las demás, que actualizan su copia del inventario global. Al arrancar, cada sede publica su inventario y envía `SYNC_SOLICITUD` para que las demás vuelvan a publicar el suyo.
- **Reservas.** Para un pedido que necesita productos de otra sede, se envía `RESERVAR`; la sede proveedora aplica `Inventario.reservar` (todo o nada) y responde con `RESPUESTA_RESERVA`. Luego `CONFIRMAR` (la reserva pasa a venta) o `LIBERAR` (se devuelven las unidades).
- **Sede que no responde.** Una reserva remota espera la respuesta un máximo de `--timeout` ms (5 s por defecto). Si se vence, `reservarEn` devuelve `false`.
- **Mensajes duplicados.** Cada mensaje lleva un id único. `TransporteSinDuplicados` (patrón Decorator) descarta los ya procesados y guarda los ids en `datos/<SEDE>/mensajes-procesados.txt`, así un duplicado tardío no vuelve a reservar un pedido ya confirmado.
- **Sin pérdida de mensajes.** Colas durables, mensajes persistentes y confirmación (`ack`) solo después de procesar.

### Topología en RabbitMQ

| Elemento | Tipo | Uso |
|---|---|---|
| `convitec.sedes` | exchange `direct`, clave = código de la sede | mensajes dirigidos: `RESERVAR`, `RESPUESTA_RESERVA`, `CONFIRMAR`, `LIBERAR` |
| `convitec.sync` | exchange `fanout` | mensajes a todas: `SYNC`, `SYNC_SOLICITUD` |
| `convitec.sede.<SEDE>` | cola durable por sede | enlazada a los dos exchanges |

Los mensajes son JSON plano con valores de texto (`CodecMensaje`).

### API para pedidos (persona 3)

```java
ServicioMensajeria mensajeria = ...; // una por sede (la crea NodoSede)

// Funcionan igual con la sede local o una remota:
boolean ok = mensajeria.reservarEn("SJO", "PED-7", new String[]{"BEB-001"}, new int[]{4});
mensajeria.confirmarEn("SJO", "PED-7");   // ruta válida: la reserva pasa a venta
mensajeria.liberarEn("SJO", "PED-7");     // ruta inválida o falta algo: devuelve las unidades
```

| Método | Devuelve |
|---|---|
| `reservarEn(sede, idPedido, codigos[], cantidades[])` | `true` si se apartó; `false` si no alcanza, la sede no respondió a tiempo o no se pudo enviar |
| `confirmarEn(sede, idPedido)` | local: `false` si no había reserva; remota: `true` si el mensaje se envió |
| `liberarEn(sede, idPedido)` | igual que `confirmarEn` |

Reglas de uso:
1. Usar **el mismo `idPedido` en todas las sedes** del pedido.
2. Si `reservarEn` devuelve `false` en cualquier sede, hay que llamar `liberarEn` en **todas** las sedes ya consultadas, incluida la que falló: si fue por falta de respuesta, esa sede pudo haber reservado igual. Liberar es seguro aunque no haya reserva.
3. Un código de sede desconocido lanza `IllegalArgumentException`.

### Diagrama de clases

```mermaid
classDiagram
    class ServicioMensajeria {
        +iniciar()
        +reservarEn(sede, idPedido, codigos, cantidades) boolean
        +confirmarEn(sede, idPedido) boolean
        +liberarEn(sede, idPedido) boolean
        +cerrar()
    }
    class Transporte {
        <<interface>>
        +iniciar(sedeLocal, receptor)
        +enviar(sedeDestino, mensaje)
        +difundir(mensaje)
        +cerrar()
    }
    class TransporteRabbitMQ
    class RedMemoria
    class TransporteSinDuplicados
    class Mensaje {
        <<record>>
        id, tipo, origen, destino, idPedido, correlacion
    }
    class CodecMensaje
    class NodoSede
    class ConsolaSede
    ServicioMensajeria --> Transporte
    ServicioMensajeria --> Inventario
    ServicioMensajeria ..> Mensaje
    Transporte <|.. TransporteRabbitMQ
    Transporte <|.. RedMemoria : pruebas
    Transporte <|.. TransporteSinDuplicados
    TransporteSinDuplicados o--> Transporte : decora
    TransporteRabbitMQ ..> CodecMensaje
    NodoSede --> ServicioMensajeria
    NodoSede --> ConsolaSede
    ConsolaSede --> ServicioMensajeria
```

### Instalar RabbitMQ (Windows)

1. Instalar Erlang como administrador: `winget install --id Erlang.ErlangOTP -e`
2. Instalar RabbitMQ con el instalador de <https://github.com/rabbitmq/rabbitmq-server/releases> (versión compatible con la de Erlang), como administrador. Queda como servicio de Windows, en el puerto 5672.
3. Opcional, panel web en <http://localhost:15672> (usuario `guest`, clave `guest`), desde la carpeta `sbin` de RabbitMQ y como administrador:
   ```powershell
   .\rabbitmq-plugins.bat enable rabbitmq_management
   ```
   Si `rabbitmqctl` falla con "Erlang distribution failed", copiar la cookie del servicio y reiniciar:
   ```powershell
   Copy-Item "C:\Windows\System32\config\systemprofile\.erlang.cookie" "$env:USERPROFILE\.erlang.cookie" -Force
   Restart-Service RabbitMQ
   ```

### Ejecutar una sede

Una instancia por sede, cada una en su terminal (o en su computadora):

```powershell
mvn compile exec:java "-Dexec.args=--sede SJO"
mvn compile exec:java "-Dexec.args=--sede LIB --rabbit-host 192.168.0.10 --usuario convitec --clave <clave>"
```

| Opción | Por defecto | Significado |
|---|---|---|
| `--sede <CODIGO>` | (obligatoria) | código de esta sede |
| `--sedes <A,B,C,D>` | `LIB,ALA,SJO,LIM` | códigos de todas las sedes |
| `--rabbit-host <host>` | `localhost` | máquina donde corre RabbitMQ |
| `--rabbit-puerto <n>` | `5672` | puerto de RabbitMQ |
| `--usuario`, `--clave` | `guest` / `guest` | credenciales de RabbitMQ |
| `--datos <carpeta>` | `datos/<CODIGO>` | archivos locales de la sede |
| `--semilla <archivo>` | `datos/productos-semilla.json` | catálogo inicial |
| `--timeout <ms>` | `5000` | espera máxima de una reserva remota |
| `--salidas <HH:mm,...>` | `11:00,15:00` | horas de salida de distribución (hora de Costa Rica); sirve para probar una salida sin esperar a las 11:00 o 15:00 |

**Probar una salida de distribución a mano.** Al arrancar, la sede imprime la hora de su próxima salida. Para no esperar a las 11:00 o 15:00, se arranca con horas cercanas a la actual; por ejemplo, si son las 2:30 p. m.:

```powershell
mvn compile exec:java "-Dexec.args=--sede SJO --salidas 14:35,15:00"
```

A las 14:35 la sede ejecuta las entregas de sus pedidos pendientes, igual que lo haría a las 11:00 o 15:00. Después se programa la siguiente hora de la lista.

**Iniciar todo con un solo archivo (Windows).** Doble clic en `INICIAR-CONVITEC.bat`, en la raíz del proyecto. Pregunta (con ENTER se usa lo normal) qué sedes levantar en esa computadora, dónde corre RabbitMQ, si se quiere una hora de salida de prueba y si se empieza con datos limpios. Después compila, abre una ventana por sede y una pestaña del navegador por cada sede (SJO 8080, ALA 8081, LIB 8082, LIM 8083). Para terminar, se cierran las ventanas negras.

Cada instancia abre una consola de prueba: `ayuda`, `global`, `local`, `entrada <codigo> <cant>`, `reservar <sede> <pedido> <cod:cant,...>`, `confirmar <sede> <pedido>`, `liberar <sede> <pedido>`, `salir`.

### Probar en dos computadoras

El usuario `guest` de RabbitMQ solo funciona desde la misma máquina. En la computadora que aloja RabbitMQ (administrador, desde `sbin`):

```powershell
.\rabbitmqctl.bat add_user convitec <clave>
.\rabbitmqctl.bat set_permissions -p / convitec ".*" ".*" ".*"
New-NetFirewallRule -DisplayName "RabbitMQ 5672" -Direction Inbound -Protocol TCP -LocalPort 5672 -Action Allow
```

Las sedes de la otra computadora se inician con `--rabbit-host <IP de la que aloja RabbitMQ> --usuario convitec --clave <clave>`. Ambas computadoras deben estar en la misma red.

### Pruebas

`mvn test` incluye las pruebas de mensajería: codificación de mensajes, descarte de duplicados (también tras reiniciar), sincronización entre sedes, reserva, confirmación y liberación remotas, sede que no responde, mensajes inválidos y consola. Usan `RedMemoria`, una red en memoria, así que no necesitan RabbitMQ.

## Módulo de gestión de pedidos (`convitec.pedidos`)

Cada sede crea un `GestorPedidos`. Un pedido tiene uno o varios productos y un punto de entrega, y puede usar productos
de cualquier sede.

### Cómo se registra un pedido

1. **Elegir proveedores.** Con el catálogo global, cada producto lo surte una sola sede: la local si le alcanza; si no,
   la que tenga más unidades disponibles. Si ninguna sede tiene la cantidad completa, el pedido se rechaza sin reservar.
2. **Reservar** en cada sede proveedora con `reservarEn` (local directo, remotas por mensaje). Todas usan el mismo id.
3. **Validar la ruta** desde la sede hasta el destino (`ValidadorRuta`).
4. **Confirmar** en todas las sedes (se descuentan las existencias) y dejar el pedido pendiente de entrega. Si falló
   una reserva o no hay ruta, se **liberan las reservas en todas las sedes consultadas** y el pedido queda rechazado con
   el motivo.

```java
GestorPedidos pedidos = new GestorPedidos(inventario, mensajeria, new ValidadorRutaPendiente(), Path.of("datos", "SJO"));
pedidos.recuperarPedidosInterrumpidos();   // después de mensajeria.iniciar()

ResultadoPedido r = pedidos.registrarPedido("Cartago", new String[]{"BEB-001", "SNK-002"}, new int[]{3, 1});
System.out.println(r.mensaje());           // "Pedido SJO-000001 aceptado: ..." o "... rechazado: <motivo>."
```

### API para el equipo

| Método | Uso |
|---|---|
| `registrarPedido(destino, codigos[], cantidades[])` | Registra y devuelve `ResultadoPedido` (aceptado o rechazado, con mensaje) |
| `historial()` | Todos los pedidos de la sede, en orden de registro |
| `pendientes()` | Pedidos aceptados sin entregar |
| `entregados()` | Pedidos entregados: el historial de ventas |
| `buscar(id)` | Un pedido o `null` |
| `destinosPendientes()` | Destinos sin repetir, para planificar el recorrido |
| `pendientesHacia(destino)` | Pedidos que se entregan en una misma parada |
| `marcarEntregado(id, minutos)` | Lo pasa a entregado con la fecha y el tiempo de traslado |
| `recuperarPedidosInterrumpidos()` | Al iniciar: libera o confirma lo que quedó a medias |

`Pedido` ofrece `id()`, `fecha()`, `estado()`, `destino()`, `lineas()`, `sedesProveedoras()`, `monto()`, `motivo()`,
`fechaEntrega()`, `minutosTraslado()` y `rendimiento()` (monto / minutos, para "peores pedidos").

### Estructuras y persistencia

- Historial y pendientes son dos `ArbolAVL` indexados por id. Los ids llevan ceros a la izquierda (`SJO-000042`), así
  el recorrido en orden devuelve los pedidos en el orden de registro sin ordenar: buscar, agregar y sacar un pendiente
  cuestan O(log n).
- `datos/<SEDE>/pedidos.json`, con escritura atómica. El pedido se guarda como `EN_PROCESO` antes de reservar y como
  `PENDIENTE` antes de confirmar. Si la sede se cae a la mitad, al reiniciar se liberan las reservas de los pedidos
  en proceso y se reenvían las confirmaciones que no salieron (confirmar y liberar son idempotentes).

### Pendiente

- [x] Integrar el módulo de Ventas y estadísticas. Debe mostrar el historial de ventas por sede, el producto estrella por ingresos y los pedidos entregados con menor rendimiento.
- [ ] Probar las cuatro sedes en al menos dos computadoras conectadas. Verificar la sincronización del inventario, el registro de pedidos entre sedes y su entrega.
- [ ] Verificar las salidas automáticas a las 11:00 a. m. y a las 3:00 p. m. con la configuración real.
- [x] Completar el diagrama UML del sistema e incluir las clases y relaciones de Distribución. Ver [docs/uml-sistema.md](docs/uml-sistema.md).
- [x] Completar el documento de diseño con los apartados DI1–DI4. Ver [docs/diseno-di1-di4.md](docs/diseno-di1-di4.md) (también en PDF: `docs/diseno-di1-di4.pdf`).

## Interfaz web (`convitec.web`)

Cada sede abre su propia interfaz al arrancar (`NodoSede`), solo en `127.0.0.1`:

| Sede | URL |
|---|---|
| SJO | <http://127.0.0.1:8080/> |
| ALA | <http://127.0.0.1:8081/> |
| LIB | <http://127.0.0.1:8082/> |
| LIM | <http://127.0.0.1:8083/> |

`ServidorWeb` sirve cada archivo de `src/main/resources/web/` en `/<archivo>` (`/` es `index.html`) y la API JSON. Todas
las respuestas JSON son un arreglo de objetos planos (el formato de `convitec.inventario.Json`).

### Rutas HTTP por pantalla

| Pantalla | Página | API que usa | Recibe | Devuelve |
|---|---|---|---|---|
| Todas (barra superior) | — | `GET /api/sede` | — | `[{codigo, sedes}]`, `sedes` = `"LIB,ALA,SJO,LIM"` |
| Inicio | `GET /` | — | — | menú de pantallas |
| Inventario local | `GET /inventario.html` | `GET /api/inventario/local` | — | `[{codigo, nombre, categoria, precio, existencias, reservado, disponible}]` |
| Catálogo global | `GET /catalogo.html` | `GET /api/catalogo` (cada 5 s) | — | `[{codigo, nombre, descripcion, categoria, precio, LIB, ALA, SJO, LIM, total}]`: un campo por código de sede con su disponible |
| Entrada de existencias | `GET /entrada.html` | `POST /api/inventario/entrada` | formulario `codigo=BEB-001&cantidad=5` | `200 [{codigo, disponible}]` · `400 [{error}]` código inexistente, cantidad no entera o ≤ 0 · `500 [{error}]` no se pudo guardar |
| Nuevo pedido | `GET /pedido-nuevo.html` | `GET /api/catalogo` · `GET /api/pedidos/destinos` · `POST /api/pedidos` | formulario `destino=Cartago&codigo=BEB-001&cantidad=3&codigo=SNK-002&cantidad=1` (un par `codigo`/`cantidad` por producto, en orden) | destinos: `[{nombre, alcanzable, sede}]` · registro: `200 [{aceptado, id, estado, monto, sedes, mensaje}]` (aceptado o rechazado con su motivo) · `400 [{error}]` sin destino o productos, cantidad no entera o ≤ 0, producto inexistente · `500 [{error}]` no se pudo guardar |
| Pedidos (pendientes e historial) | `GET /pedidos.html` (`#pendientes` o `#historial`) | `GET /api/pedidos[?estado=PENDIENTE\|ENTREGADO\|RECHAZADO]` (cada 5 s) · `GET /api/pedidos/detalle?id=SJO-000001` | — | `[{id, fecha, destino, estado, monto, unidades, productos, sedes, motivo, fechaEntrega, minutos}]` en orden de registro · detalle: `[{codigo, nombre, cantidad, precio, subtotal, sede}]` · `400 [{error}]` estado o pedido desconocido |
| Ventas y estadísticas | `GET /ventas.html` | `GET /api/ventas` · `GET /api/ventas/resumen` · `GET /api/ventas/peores[?n=5]` (cada 5 s) · `GET /api/pedidos/detalle?id=...` | `n`: cuántos pedidos (1 a 50, por defecto 5) | ventas y peores: `[{id, fecha, fechaEntrega, destino, productos, unidades, monto, minutos, rendimiento}]` (`rendimiento` = colones por minuto, redondeado; 0 si el traslado fue de 0 minutos) · resumen: `[{pedidos, unidades, ingresos, estrellaCodigo, estrellaNombre, estrellaUnidades, estrellaIngresos}]` · `400 [{error}]` si `n` no es entero entre 1 y 50 |

- Método equivocado → `405` con encabezado `Allow`; ruta o archivo inexistente → `404`.
- Las rutas de pedidos están en `WebPedidos` (no en `ServidorWeb`), para que cada módulo agregue las suyas en su propio
  archivo sin conflictos de Git. `ServidorWeb.iniciar` solo llama a `WebPedidos.registrar(...)` y `WebVentas.registrar(...)`.
- En los destinos aparecen también los que no tienen ruta desde la sede (`alcanzable = 0`): elegirlos muestra el rechazo
  con la liberación de reservas que pide el enunciado.
- La entrada llama a `Inventario.entradaExistencias`; la mensajería difunde el `SYNC` sola, así que el catálogo de las
  demás sedes lo muestra en su siguiente refresco.
- Los precios y cantidades son enteros (colones y unidades).

### Agregar una pantalla

1. Crear `src/main/resources/web/<nombre>.html` (nombre en minúsculas, letras, números y guiones), con
   `<link rel="stylesheet" href="/estilos.css">` y `<script src="/comun.js"></script>` al final del `<body>`.
2. Sumar su enlace a `PANTALLAS` en `comun.js` para que aparezca en la barra.
3. Si necesita datos, agregar su ruta en `ServidorWeb.iniciar` con `atender(intercambio, ruta, método, ...)`, que ya
   valida ruta y método y convierte `IllegalArgumentException` en `400`. Documentarla en la tabla de arriba.

`comun.js` también expone `sedeActual` (promesa con `{codigo, sedes}`), `colones(monto)` y `celda(fila, texto, clase)`.

### Ventas y estadísticas

- **Ventas** (`/ventas.html`) muestra el historial de ventas de la sede (pedidos entregados; al hacer clic en uno salen sus productos, cantidades y precios), el **producto estrella** y los **pedidos de menor rendimiento**. Se actualiza sola cada 5 segundos.
- **Producto estrella:** el de mayores ingresos, es decir, unidades vendidas × precio unitario sumado en todos los pedidos entregados. Si dos empatan, gana el de código menor.
- **Peores pedidos:** menor rendimiento = monto del pedido ÷ minutos de traslado. Un traslado de 0 minutos tiene rendimiento infinito, así que nunca queda entre los peores si hay otros.
- El cálculo está en `convitec.ventas.EstadisticasVentas` (un `ArbolAVL` por código de producto y una inserción ordenada en un arreglo fijo, sin `sort` ni colecciones nativas). Las rutas están en `WebVentas`.

### Distribución y entregas

- **Entregas** (`/distribucion.html`) muestra la próxima parada, el camino y el tiempo total del recorrido para los pedidos pendientes de la sede.
- **Procesar entregas** permite marcar como entregados los pedidos con una ruta alcanzable. El historial registra la fecha de entrega y los minutos de traslado.
- Cada sede en ejecución programa salidas a las **11:00 a. m.** y a las **3:00 p. m.**, hora de Costa Rica.

La prueba automática se hizo en SJO con un intervalo temporal de tres minutos. El pedido `SJO-000001` a Cartago pasó de Pendiente a Entregado sin pulsar el botón y registró 45 minutos de traslado.

El grafo de distribución se carga desde `datos/rutas.json`.
Los pesos de las conexiones representan minutos de traslado. 
`GrafoDistribucion`usa Dijkstra para calcular los caminos de menor tiempo entre ubicaciones.
Los destinos inalcanzables se informan y sus pedidos quedan pendientes.

| Método y ruta | Qué hace |
|---|---|
| `GET /api/distribucion/recorrido` | Consulta el recorrido de los pedidos pendientes sin cambiar su estado. Devuelve el tiempo total, los tramos y los destinos inalcanzables. |
| `POST /api/distribucion/entregar` | Procesa las entregas de los pedidos pendientes con destino alcanzable. Devuelve los pedidos entregados, sus minutos de traslado y el total del recorrido. |

#### Diagrama de clases de Distribución

```mermaid
classDiagram
    direction TB

    class NodoSede {
        -proximaSalida(ahora) ZonedDateTime
        -programarSalida(programador, pedidos, grafo)
    }

    class ServidorWeb {
        -recorridoDistribucion(pedidos, grafo) String
        +procesarEntregas(pedidos, grafo) String
    }

    class GrafoDistribucion {
        +cargar(archivo) GrafoDistribucion
        +esAlcanzable(origen, destino) boolean
        +caminoMinimo(origen, destino) Camino
        +planificar(sede, destinosPendientes) Recorrido
    }

    class GestorPedidos {
        +destinosPendientes() String[]
        +pendientesHacia(destino)
        +marcarEntregado(id, minutos)
    }

    class ValidadorRutaGrafo {
        +esAlcanzable(codigoSede, destino) boolean
    }

    class ValidadorRuta {
        <<interface>>
    }

    class Recorrido {
        +tramos() Camino[]
        +destinosInalcanzables() String[]
        +minutosTotales() long
    }

    class Camino {
        +ubicaciones() String[]
        +minutos() long
    }

    NodoSede ..> ServidorWeb : ejecuta la salida programada
    NodoSede ..> GrafoDistribucion : carga las rutas
    ServidorWeb ..> GrafoDistribucion : planifica el recorrido
    ServidorWeb ..> GestorPedidos : consulta y actualiza pedidos
    GestorPedidos ..> ValidadorRuta : valida el destino
    ValidadorRuta <|.. ValidadorRutaGrafo
    ValidadorRutaGrafo --> GrafoDistribucion : consulta alcanzabilidad
    GrafoDistribucion ..> Recorrido : devuelve
    Recorrido --> "0..*" Camino : tramos
```


## Requerimientos extra

Funcionalidades que van más allá de lo mínimo que pide el enunciado:

1. **Reserva en dos fases con tiempo de espera.** Un pedido reserva, confirma o libera en cada sede proveedora; si una sede no responde en `--timeout` ms (5 s por defecto) el pedido se rechaza y se liberan todas las reservas. Ver `ServicioMensajeria` y `GestorPedidos`.
2. **Mensajes sin duplicados.** El decorador `TransporteSinDuplicados` descarta mensajes ya procesados y guarda sus ids en `datos/<SEDE>/mensajes-procesados.txt`, de modo que una entrega repetida no vuelve a reservar.
3. **Recuperación de pedidos interrumpidos.** Si una sede se cierra con un pedido en `EN_PROCESO`, al reiniciar `recuperarPedidosInterrumpidos()` libera las reservas o reenvía las confirmaciones. Ver `GestorPedidos`.
4. **Salidas programadas a las 11:00 a. m. y 3:00 p. m.** (hora de Costa Rica), configurables con `--salidas HH:mm,HH:mm` para probarlas a mano, con el cálculo de la próxima salida probado en `NodoSedeSalidasTest`. Ver `NodoSede.proximaSalida`.
5. **API web JSON por módulo y filtro por estado.** Cada módulo registra sus propias rutas (`WebPedidos`, `WebVentas`) y `GET /api/pedidos?estado=PENDIENTE|ENTREGADO|RECHAZADO` filtra el historial.
6. **Red de mensajería en memoria para pruebas.** `RedMemoria` sustituye a RabbitMQ y permite probar sincronización y reservas entre sedes en una sola JVM, sin instalar nada.
7. **Estadística de rendimiento de pedidos.** Los peores pedidos se miden por monto entre minutos de traslado (un traslado de 0 minutos cuenta como el mejor caso). Ver `EstadisticasVentas`.
8. **Documento de diseño con dos aspectos comparados** (red de distribución y comunicación entre sedes), con diagramas y requerimientos de seguridad, costo y contexto. Ver [docs/diseno-di1-di4.md](docs/diseno-di1-di4.md) y su PDF.

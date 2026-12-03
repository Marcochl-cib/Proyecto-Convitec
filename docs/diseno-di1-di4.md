# Documento de diseño – ConviTEC (atributo Diseño, DI1–DI4)

Curso CE1103 Algoritmos y Estructuras de Datos 1 · Proyecto 2 · Instituto Tecnológico de Costa Rica

Este documento sigue los seis apartados que pide el enunciado. El aspecto del proyecto sobre el que se comparan
soluciones (apartados 2 a 5) es **cómo se comunican las sedes y cómo se coordinan las reservas de inventario
entre ellas**, porque es la decisión que más condiciona el resto del sistema.

| Apartado del enunciado | Atributo | Sección |
|---|---|---|
| 1. Necesidades y requerimientos | DI1 | [1](#1-necesidades-y-requerimientos-di1) |
| 2. Soluciones propuestas | DI2 | [2](#2-soluciones-propuestas-di2) |
| 3. Comparativa | DI2 | [3](#3-comparativa-di2) |
| 4. Solución seleccionada | DI2 | [4](#4-solución-seleccionada-di2) |
| 5. Diseño de la solución | DI3 | [5](#5-diseño-de-la-solución-seleccionada-di3) |
| 6. Validación | DI4 | [6](#6-validación-del-diseño-final-di4) |

---

## 1. Necesidades y requerimientos (DI1)

**Problema.** ConviTEC es una cadena de tiendas de conveniencia con cuatro sedes (Liberia, Alajuela, San José y
Limón; pueden variar en la defensa). Cada sede lleva su propio inventario y sus propios pedidos, pero un
dependiente debe poder ver la disponibilidad de todas las sedes y registrar un pedido que incluya productos de
otras. Cada sede es una aplicación independiente, posiblemente en otra computadora, y no puede leer los datos
de las demás. Los pedidos se entregan en recorridos que minimizan el tiempo de traslado.

**Usuarios.** Dependientes de cada sede, que consultan y operan solo sobre su sede (salvo el catálogo global).

### 1.1 Requerimientos funcionales

| ID | Requerimiento |
|---|---|
| RF-01 | Consultar el catálogo global con la disponibilidad de cada producto en todas las sedes. |
| RF-02 | Registrar entradas de unidades en el inventario local. |
| RF-03 | Descontar del inventario las existencias de los pedidos aceptados. |
| RF-04 | Sincronizar el inventario global entre sedes mediante mensajes. |
| RF-05 | Registrar pedidos con uno o varios productos, cantidades y un punto de entrega. |
| RF-06 | Reservar los productos en las sedes que los suministran; si una reserva falla, el pedido completo se rechaza. |
| RF-07 | Validar que exista una ruta hacia el destino; si no existe, rechazar el pedido y liberar todas las reservas. |
| RF-08 | Conservar los pedidos pendientes y el historial de pedidos, con las sedes que participaron. |
| RF-09 | Calcular el recorrido de entregas con Dijkstra, recalculando tras cada entrega, y registrar el tiempo total. |
| RF-10 | Salidas de distribución automáticas a las 11:00 a. m. y a las 3:00 p. m. (hora de Costa Rica). |
| RF-11 | Mostrar el historial de ventas (productos, cantidades, fechas y montos) de la sede. |
| RF-12 | Identificar el producto estrella por ingresos (unidades vendidas × precio unitario). |
| RF-13 | Identificar los pedidos entregados con menor rendimiento (monto ÷ minutos de traslado). |
| RF-14 | Interfaz web por sede con las consultas y operaciones anteriores y mensajes de aceptación o rechazo. |

### 1.2 Requerimientos no funcionales (del enunciado)

| ID | Requerimiento | Enunciado |
|---|---|---|
| RNF-01 | Java con programación orientada a objetos. | RNF 2 |
| RNF-02 | Interfaz, lógica, estructuras de datos y persistencia separadas. | RNF 3 |
| RNF-03 | Git con ramas `main` y `development`; al menos 5 commits significativos por integrante. | RNF 4–5 |
| RNF-04 | Estructuras de datos y algoritmos de ordenamiento y búsqueda propios; sin colecciones nativas. | RNF 6, 9 |
| RNF-05 | Catálogo local en una estructura jerárquica de consulta rápida, con la elección justificada. | RNF 7 |
| RNF-06 | Red de distribución como grafo ponderado con matriz de adyacencia; Dijkstra propio. | RNF 8, 10 |
| RNF-07 | Casos especiales: colecciones vacías, elementos inexistentes, duplicados y destinos inalcanzables. | RNF 11 |
| RNF-08 | Cuatro sedes como instancias independientes, ejecutables en distintas computadoras. | RNF 12 |
| RNF-09 | Comunicación entre sedes solo por paso de mensajes; ninguna sede accede a los datos de otra. | RNF 13–14 |
| RNF-10 | Persistencia local por sede y reconstrucción de las estructuras al reiniciar. | RNF 15–16 |
| RNF-11 | Sin sistemas gestores de bases de datos. | RNF 17 |
| RNF-12 | Manejo correcto de entradas inválidas y errores de ejecución o comunicación. | RNF 18 |
| RNF-13 | Pruebas de estructuras, algoritmos, comunicación y persistencia, con casos normales y excepcionales. | RNF 19 |
| RNF-14 | README con instrucciones y diagrama UML de clases. | RNF 20 |

### 1.3 Requerimientos de seguridad, costo, carbono y contexto

Los criterios que menciona el atributo de Diseño, aplicados a este sistema. Donde no aplica, se dice por qué.

| ID | Aspecto | Requerimiento | ¿Aplica? |
|---|---|---|---|
| RNS-01 | Seguridad de la información | La conexión entre sedes no debe usar credenciales por defecto fuera de la computadora local; el servidor web solo atiende en la propia máquina (`127.0.0.1`). | Sí |
| RNS-02 | Integridad de los datos | Un mensaje repetido o una caída de la red no deben duplicar reservas ni perder pedidos. | Sí |
| RNS-03 | Costo total de la vida | Usar software libre y gratuito (Java, Maven, RabbitMQ, JUnit), sin licencias ni servidores de pago; que cada sede funcione en un equipo común. | Sí |
| RNS-04 | Carbono neto cero y recursos | Reducir el traslado (el recorrido prioriza el destino más cercano en tiempo) y evitar tráfico de red innecesario (mensajes pequeños, sin consultas periódicas entre sedes). | Sí, de forma parcial |
| RNS-05 | Aspectos culturales y sociales | Interfaz en español, montos en colones, hora de Costa Rica y lenguaje claro para dependientes sin formación técnica. | Sí |
| RNS-06 | Salud y seguridad pública | El sistema solo administra inventario y pedidos de productos de conveniencia; no controla fechas de vencimiento, alérgenos ni productos regulados. | No aplica |
| RNS-07 | Aspectos ambientales adicionales | No se modelan empaques, residuos ni emisiones reales del transporte. | No aplica |

Nota sobre RNS-04: el enunciado asume que el traslado entre sedes ocurre antes del despacho y no suma tiempo ni
costo, así que el sistema no mide emisiones. Lo que sí hace es minimizar el tiempo de entrega.

---

## 2. Soluciones propuestas (DI2)

**Aspecto analizado:** comunicación entre sedes y coordinación de las reservas de inventario (RF-04, RF-06,
RF-07, RNF-08, RNF-09, RNS-02).

Cada solución resuelve dos preguntas: ¿cómo se entera una sede de lo que hay en las demás? y ¿cómo se reserva
un producto en otra sede sin que dos pedidos se lo disputen?

### Solución A – Intermediario de mensajes (RabbitMQ) con reserva en dos fases

Cada sede tiene una cola durable en un intermediario. Para la disponibilidad, la sede difunde un mensaje cada
vez que cambia su inventario. Para un pedido, la sede que lo registra pide la reserva a la sede dueña del
producto, espera su respuesta y después confirma o libera.

```mermaid
flowchart LR
    S1[Sede LIB] -->|mensaje| B((Intermediario<br/>RabbitMQ))
    S2[Sede ALA] -->|mensaje| B
    S3[Sede SJO] -->|mensaje| B
    S4[Sede LIM] -->|mensaje| B
    B -->|cola durable| S1
    B -->|cola durable| S2
    B -->|cola durable| S3
    B -->|cola durable| S4
```

### Solución B – Llamadas directas entre sedes (HTTP)

Cada sede expone una API HTTP y las demás la invocan directamente: para consultar disponibilidad cada cierto
tiempo y para reservar, confirmar o liberar. No hay intermediario; cada sede necesita conocer la dirección de
las otras tres.

```mermaid
flowchart LR
    S1[Sede LIB] <-->|HTTP| S2[Sede ALA]
    S1 <-->|HTTP| S3[Sede SJO]
    S1 <-->|HTTP| S4[Sede LIM]
    S2 <-->|HTTP| S3
    S2 <-->|HTTP| S4
    S3 <-->|HTTP| S4
```

### Solución C – Coordinador central de inventario

Un servicio central guarda el inventario global y decide todas las reservas. Las sedes le envían sus cambios y
le piden reservar. Las sedes quedan como clientes del coordinador.

```mermaid
flowchart LR
    S1[Sede LIB] --> C[(Coordinador central<br/>inventario global)]
    S2[Sede ALA] --> C
    S3[Sede SJO] --> C
    S4[Sede LIM] --> C
```

---

## 3. Comparativa (DI2)

Criterios tomados de los requerimientos. ✔ cumple, ◐ cumple con reservas, ✘ no cumple.

| Criterio | Requerimiento | A. Intermediario de mensajes | B. HTTP directo | C. Coordinador central |
|---|---|---|---|---|
| Comunicación por paso de mensajes | RNF-09 | ✔ nativo | ◐ son llamadas a procedimientos remotos, no mensajes | ◐ mensajes, pero hacia un único punto |
| Cada sede es independiente y no accede a datos ajenos | RNF-08, RNF-09 | ✔ solo envía mensajes; la dueña decide | ✔ | ✘ el inventario global vive fuera de las sedes |
| Tolera que una sede esté caída | RNS-02 | ✔ la cola durable guarda `CONFIRMAR` y `LIBERAR` hasta que vuelva | ✘ la llamada falla y hay que reintentar a mano | ✘ si cae el coordinador, ninguna sede reserva |
| Sin pérdida ni duplicación de mensajes | RNS-02 | ◐ el intermediario puede repetir entregas; se resuelve con ids y un decorador | ◐ los reintentos duplican llamadas | ✔ un solo punto lo controla |
| Sin punto único de falla | RNF-08 | ◐ el intermediario es un punto compartido (se mitiga con colas durables) | ✔ | ✘ |
| Complejidad de implementación | — | ◐ requiere el intermediario y una librería cliente | ◐ cada sede es servidor y cliente, y debe conocer las 3 direcciones | ✔ la más simple |
| Facilidad de probar sin red | RNF-13 | ✔ se sustituye por una red en memoria | ◐ requiere levantar servidores | ◐ |
| Costo | RNS-03 | ✔ RabbitMQ es gratuito | ✔ | ◐ un servidor adicional |
| Tráfico de red | RNS-04 | ✔ mensajes pequeños solo ante cambios | ✘ consultas periódicas entre todas las sedes | ✔ |

---

## 4. Solución seleccionada (DI2)

**Se selecciona la solución A: intermediario de mensajes (RabbitMQ) con reserva en dos fases.**

Razones:

1. Es la única que cumple a la vez RNF-09 (mensajes) y RNF-08 (sedes independientes), sin que el inventario de una
   sede se guarde fuera de ella.
2. Las colas durables resuelven la caída temporal de una sede sin lógica de reintentos propia: el mensaje espera.
3. Los dos riesgos que tiene (duplicados y falta de respuesta) tienen solución acotada: un decorador que descarta
   mensajes ya procesados y un tiempo máximo de espera en la reserva.
4. Permite probar toda la lógica en una sola JVM con una red en memoria, sin instalar nada.
5. No cuesta dinero y el tráfico es mínimo: solo se envía algo cuando cambia el inventario.

Lo que se acepta como costo: el intermediario es un componente compartido. Se mitiga con colas y mensajes
persistentes, y con que cada sede sigue funcionando con su inventario local si el intermediario no está
disponible al momento de consultar.

---

## 5. Diseño de la solución seleccionada (DI3)

### 5.1 Arquitectura

```mermaid
flowchart TB
    W[Interfaz web / Pedidos] --> SM[ServicioMensajeria]
    SM --> INV[Inventario local<br/>árbol AVL]
    SM --> T{{Transporte}}
    T --> TSD[TransporteSinDuplicados<br/>decorador]
    TSD --> TR[TransporteRabbitMQ]
    T --> RM[RedMemoria<br/>solo pruebas]
    TR --> RMQ((RabbitMQ))
```

- **Strategy:** `Transporte` es una interfaz con dos implementaciones intercambiables. La lógica de pedidos y
  reservas no sabe si hay un intermediario real o una red en memoria.
- **Decorator:** `TransporteSinDuplicados` envuelve a otro transporte y descarta mensajes cuyo id ya procesó;
  los ids se guardan en `datos/<SEDE>/mensajes-procesados.txt`.
- **Observer:** `Inventario` avisa cada cambio de disponibilidad a un oyente (`CambioInventario`); la mensajería
  lo usa para difundir el `SYNC`.
- El diagrama de clases completo del sistema está en [uml-sistema.md](uml-sistema.md).

### 5.2 Topología en RabbitMQ

| Elemento | Tipo | Uso |
|---|---|---|
| `convitec.sedes` | exchange `direct`, clave = código de sede | `RESERVAR`, `RESPUESTA_RESERVA`, `CONFIRMAR`, `LIBERAR` |
| `convitec.sync` | exchange `fanout` | `SYNC`, `SYNC_SOLICITUD` |
| `convitec.sede.<SEDE>` | cola durable, una por sede | enlazada a ambos exchanges |

### 5.3 Mensajes

| Tipo | Ruta | Efecto en quien lo recibe |
|---|---|---|
| `SYNC` | a todas | actualiza su copia de la disponibilidad global del producto |
| `SYNC_SOLICITUD` | a todas | vuelve a publicar su inventario (se envía al arrancar) |
| `RESERVAR` | a la sede dueña | aplica `Inventario.reservar` (todo o nada) y responde |
| `RESPUESTA_RESERVA` | a quien reservó | despierta la espera con ese id de correlación |
| `CONFIRMAR` | a la sede dueña | la reserva pasa a venta |
| `LIBERAR` | a la sede dueña | se devuelven las unidades reservadas |

### 5.4 Reserva en dos fases de un pedido

```mermaid
sequenceDiagram
    participant U as Dependiente
    participant G as GestorPedidos (sede origen)
    participant M as ServicioMensajeria
    participant P as Sede proveedora
    participant R as Grafo (rutas)
    U->>G: registrar pedido (destino y productos)
    G->>M: reservarEn(sede proveedora, idPedido)
    M->>P: RESERVAR
    P-->>M: RESPUESTA_RESERVA (true o false)
    M-->>G: resultado de la reserva
    G->>R: esAlcanzable(sede, destino)
    alt todo reservado y hay ruta
        G->>M: confirmarEn(cada sede proveedora)
        M->>P: CONFIRMAR
        G-->>U: pedido aceptado (pendiente de entrega)
    else falló una reserva, no hay ruta o no respondió a tiempo
        G->>M: liberarEn(todas las sedes consultadas)
        M->>P: LIBERAR
        G-->>U: pedido rechazado con su motivo
    end
```

Reglas de diseño que salen de este flujo:

1. Se usa el **mismo id de pedido** en todas las sedes que participan.
2. Si falla una reserva, se libera en **todas** las sedes consultadas, incluida la que falló: si fue por falta de
   respuesta, esa sede pudo haber reservado igual. Liberar es seguro aunque no exista la reserva.
3. `reservarEn` espera como máximo `--timeout` ms (5 s por defecto); pasado ese tiempo devuelve `false`.
4. `confirmarEn` y `liberarEn` no esperan respuesta: la cola durable garantiza la entrega.

### 5.5 Estados de un pedido

```mermaid
stateDiagram-v2
    [*] --> EN_PROCESO : se registra
    EN_PROCESO --> PENDIENTE : reservas confirmadas y ruta válida
    EN_PROCESO --> RECHAZADO : reserva fallida o sin ruta
    PENDIENTE --> ENTREGADO : recorrido de entrega
```

Si la sede se cierra con un pedido en `EN_PROCESO`, al reiniciar `recuperarPedidosInterrumpidos()` termina el
trabajo (reenvía confirmaciones o libera reservas), de modo que ninguna reserva queda colgada.

### 5.6 Cómo se atiende cada criterio de seguridad, costo y contexto

| ID | Decisión de diseño |
|---|---|
| RNS-01 | El servidor web escucha solo en `127.0.0.1`. El usuario `guest` de RabbitMQ solo funciona desde la misma máquina, así que para varias computadoras se crea un usuario propio con clave (pasos en el README, `--usuario` y `--clave`). |
| RNS-02 | Ids únicos por mensaje, decorador anti duplicados persistido, colas y mensajes durables, `ack` manual solo después de procesar, y recuperación de pedidos interrumpidos al reiniciar. |
| RNS-03 | Solo software libre. Cada sede corre en una computadora común; el intermediario puede estar en cualquiera de ellas. |
| RNS-04 | Solo se envía un mensaje cuando cambia el inventario (sin consultas periódicas entre sedes). El recorrido de entrega prioriza el destino más cercano con Dijkstra para reducir el tiempo de traslado. |
| RNS-05 | Pantallas y mensajes en español, montos en colones (`₡`), salidas programadas en hora de Costa Rica y un menú de pantallas simple. |

### 5.7 Otras decisiones que sostienen el diseño

| Tema | Decisión | Requerimiento |
|---|---|---|
| Catálogo local | Árbol AVL propio por código de producto: búsqueda, inserción y eliminación en O(log n). Justificación en [catalogo-avl.md](catalogo-avl.md). | RNF-04, RNF-05 |
| Pedidos | Dos árboles AVL por sede (historial y pendientes) con persistencia en JSON. | RNF-04, RNF-10 |
| Distribución | Grafo con matriz de adyacencia cargado de `datos/rutas.json`; Dijkstra propio, ejecutado de nuevo tras cada entrega. | RNF-06 |
| Ventas | Producto estrella acumulado en un AVL por código; los peores pedidos se eligen por inserción ordenada en un arreglo fijo, sin `sort`. | RNF-04, RF-12, RF-13 |
| Persistencia | Archivos JSON por sede con lector y escritor propios, sin base de datos. | RNF-10, RNF-11 |
| Web | `com.sun.net.httpserver` del JDK; cada módulo registra sus propias rutas (`WebPedidos`, `WebVentas`). | RNF-02 |

---

## 6. Validación del diseño final (DI4)

### 6.1 Pruebas automatizadas

`mvn test` ejecuta 147 pruebas sin fallos ni errores. Las que sustentan este diseño:

| Requerimiento | Evidencia |
|---|---|
| RF-04, RNF-09 | `ServicioMensajeriaTest` (15 pruebas): sincronización, reserva remota, confirmación, liberación, mensajes mal formados y sedes que no responden. |
| RNS-02 | `TransporteSinDuplicadosTest` y `ServicioMensajeriaTest`: un `RESERVAR` repetido después de confirmar no vuelve a apartar unidades. `CodecMensajeTest`: mensajes inválidos se rechazan. |
| RF-05, RF-06, RF-07, RF-08 | `GestorPedidosTest` (21 pruebas): varios productos, rechazo por destino inalcanzable con liberación de reservas, historial y pendientes. |
| RNF-10 | `PersistenciaPedidosTest`, `PersistenciaInventarioTest`: guardar, reiniciar y recuperar; recuperación de pedidos interrumpidos. |
| RF-01, RF-02, RF-03, RNF-05 | `InventarioGlobalTest`, `InventarioTest`, `ReservasTest`, `ArbolAVLTest`. |
| RNF-06 (validación de rutas) | `ValidadorRutaGrafoTest`. |
| RF-10 | `NodoSedeSalidasTest`: antes de las 11:00, entre las 11:00 y las 15:00, después de las 15:00, justo en cada hora, cambio de día y de año. |
| RF-11, RF-12, RF-13 | `EstadisticasVentasTest` (10) y `WebVentasTest` (8): producto estrella por ingresos aunque venda menos unidades, empates, rendimiento con traslado de 0 minutos, cantidad inválida. |
| RF-14, RNF-02 | `ServidorWebTest`, `WebPedidosTest`, `WebVentasTest`: rutas, métodos y códigos de respuesta (200, 400, 404, 405, 500). |

Los casos especiales de RNF-07 están cubiertos así: colecciones vacías (sin ventas, sin pedidos), elementos
inexistentes (producto o pedido que no existe), duplicados (mensajes repetidos, empates de ingresos) y destinos
inalcanzables (pedido rechazado con liberación de reservas).

### 6.2 Pruebas con RabbitMQ real

- Con dos sedes en la misma computadora, SJO registró un pedido con ALA como sede proveedora: el inventario de
  ALA bajó de 5 a 3 unidades y quedó con 0 reservadas.
- Con dos sedes en terminales separadas (LIB y SJO) se probó la comunicación por mensajes entre ellas.
- Un destino inalcanzable provocó el rechazo del pedido y la liberación de sus reservas.
- Por consola, un pedido de SJO a Cartago se marcó como entregado en 45 minutos y salió de la lista de pendientes.

### 6.3 Resumen frente a los requerimientos

| Requerimientos | Estado |
|---|---|
| RF-01 a RF-09, RF-11 a RF-14 | Validados con pruebas automatizadas y pruebas manuales. |
| RF-10 (salidas a las 11:00 y 15:00) | El cálculo de la próxima salida se valida con pruebas unitarias (`NodoSedeSalidasTest`); **pendiente** observar una salida real a esa hora. |
| RNF-01 a RNF-07, RNF-09 a RNF-14 | Validados. |
| RNF-08 (varias computadoras) | Validado con varias sedes en una computadora; **pendiente** la prueba en al menos dos computadoras, incluida Liberia. |
| RNS-01 a RNS-05 | Atendidos en el diseño (sección 5.6). RNS-01 con la prueba entre computadoras todavía pendiente. |
| RNS-06, RNS-07 | No aplican. |

### 6.4 Limitaciones conocidas

- El intermediario es un componente compartido: si RabbitMQ no está disponible, las reservas entre sedes fallan
  (devuelven `false`) y los pedidos que las necesiten se rechazan. Los pedidos y el inventario locales siguen
  funcionando.
- Los códigos de producto no pueden contener comas (las listas de una reserva viajan separadas por coma).
- La disponibilidad global es una copia sincronizada por mensajes y puede estar levemente desactualizada; la
  reserva siempre la decide la sede dueña del producto.

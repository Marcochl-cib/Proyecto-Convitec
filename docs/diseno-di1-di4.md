# Documento de diseño – ConviTEC (atributo Diseño, DI1–DI4)

**Curso:** CE1103 Algoritmos y Estructuras de Datos 1 · Proyecto 2 · Instituto Tecnológico de Costa Rica  
**Equipo:** Chavarria Leon Marco Antonio · Portuguez Hernandez Santiago · Ramirez Delgado Francisco · Vargas Araya Jan Carlo · Zhou Fernandez Carlos Dawan  
**Repositorio:** https://github.com/Marcochl-cib/Proyecto-Convitec  
**Fecha:** 2 de diciembre de 2026

Este documento sigue los seis apartados que pide el enunciado. Se comparan soluciones para **dos aspectos** del
sistema: **(1) la red de distribución** (cómo se representa el mapa de rutas) y **(2) la comunicación entre sedes**
(cómo se enteran y se reservan productos entre sedes). Los apartados 2 a 5 tratan los dos aspectos por separado.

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
de las demás. Los pedidos se entregan en recorridos que minimizan el tiempo de traslado sobre una red de rutas entre ubicaciones de Costa Rica (13 ubicaciones y 15 rutas en `datos/rutas.json`, incluidas las cuatro sedes). La red es simulada: no se usan mapas ni datos de tráfico reales.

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
| RF-15 | Representar la red como un grafo ponderado no dirigido (tiempo en minutos entre ubicaciones), cargado desde `datos/rutas.json`. |
| RF-16 | Agrupar en un mismo tramo los pedidos con el mismo destino. |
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
| RNF-15 | Casos especiales en la red: ubicaciones desconocidas, destinos inalcanzables, lista de pendientes vacía y destino igual al origen. | RNF 11 |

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

### 2.1 Aspecto 1 – Representación de la red de distribución

Requerimientos que condicionan: RF-07, RF-09, RF-15, RF-16, RNF-04, RNF-06, RNF-15.

Datos reales para comparar: 13 ubicaciones y 15 rutas (30 conexiones, porque el grafo es no dirigido). Un fragmento
de la red:

```mermaid
flowchart LR
    LIB ---|65| Cañas
    Puntarenas ---|45| Orotina
    Puntarenas ---|80| ALA
    Orotina ---|55| ALA
    ALA ---|35| SJO
    ALA ---|20| Heredia
    SJO ---|20| Heredia
    SJO ---|45| Cartago
    Cartago ---|15| Paraíso
    Paraíso ---|45| Turrialba
    SJO ---|70| Guápiles
    Guápiles ---|55| Siquirres
    Siquirres ---|65| LIM
    Turrialba ---|75| LIM
    Guápiles ---|80| Turrialba
```

LIB solo se conecta con Cañas, de modo que queda aislada del resto: cualquier pedido desde o hacia LIB fuera de
Cañas es inalcanzable (RF-07).

#### Solución 1-A – Matriz de adyacencia

Una matriz cuadrada `int[n][n]`: la celda `[i][j]` guarda los minutos entre las ubicaciones `i` y `j`, y 0 significa
que no hay ruta directa. Un arreglo aparte guarda los nombres de las ubicaciones.

```mermaid
flowchart LR
    subgraph M["Matriz tiempos (fragmento)"]
    direction TB
    F1["ALA: SJO=35, Heredia=20, Puntarenas=80, Orotina=55"]
    F2["SJO: ALA=35, Heredia=20, Cartago=45, Guápiles=70"]
    F3["Cartago: SJO=45, Paraíso=15 (resto = 0)"]
    end
    N["ubicaciones[]: LIB, Cañas, Puntarenas, ..."] --> M
```

Con 13 ubicaciones son 169 celdas y solo 30 tienen valor (18 %). Preguntar si dos ubicaciones están unidas es un
acceso directo `tiempos[i][j]`.

#### Solución 1-B – Listas de adyacencia

Para cada ubicación, una lista de pares (vecino, minutos). Solo se guardan las rutas existentes.

```mermaid
flowchart LR
    A1[ALA] --> A2["(SJO,35)"] --> A3["(Heredia,20)"] --> A4["(Puntarenas,80)"] --> A5["(Orotina,55)"]
    S1[SJO] --> S2["(ALA,35)"] --> S3["(Heredia,20)"] --> S4["(Cartago,45)"] --> S5["(Guápiles,70)"]
    C1[Cartago] --> C2["(SJO,45)"] --> C3["(Paraíso,15)"]
```

Guarda 30 pares en lugar de 169 celdas. Con las colecciones nativas prohibidas, las listas habría que
implementarlas con nodos propios.

---

### 2.2 Aspecto 2 – Comunicación entre sedes y coordinación de reservas

Requerimientos que condicionan: RF-04, RF-06, RF-07, RNF-08, RNF-09, RNS-02.

Cada solución resuelve dos preguntas: ¿cómo se entera una sede de lo que hay en las demás? y ¿cómo se reserva
un producto en otra sede sin que dos pedidos se lo disputen?

#### Solución 2-A – Intermediario de mensajes (RabbitMQ) con reserva en dos fases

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

#### Solución 2-B – Llamadas directas entre sedes (HTTP)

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

#### Solución 2-C – Coordinador central de inventario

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

### 3.1 Aspecto 1 – Representación de la red

| Criterio | Requerimiento | 1-A. Matriz de adyacencia | 1-B. Listas de adyacencia |
|---|---|---|---|
| Representar la red como grafo ponderado con matriz de adyacencia | RNF-06 (enunciado RNF 8) | ✔ es exactamente lo que se exige | ✘ el enunciado exige la matriz |
| Estructuras propias, sin colecciones nativas | RNF-04 | ✔ arreglos `int[][]` y `String[]` | ◐ requiere implementar una lista enlazada propia |
| Dijkstra propio | RNF-06 | ✔ búsqueda lineal del menor: O(n²), suficiente para 13 ubicaciones | ◐ solo mejora con un montículo propio, más código |
| Consultar si hay ruta directa y su tiempo | RF-09 | ✔ O(1) | ◐ O(grado de la ubicación) |
| Recorrer los vecinos de una ubicación | RF-09 | ◐ O(n) (recorre toda la fila) | ✔ O(grado) |
| Memoria | RNF-04 | ◐ O(n²): 169 celdas para 30 conexiones | ✔ O(n + m) |
| Destinos inalcanzables y casos especiales | RNF-15 | ✔ distancia sin calcular = infinito | ✔ igual |
| Simplicidad de implementar y probar | RNF-13 | ✔ la más simple | ◐ más código y más casos de prueba |
| Escalar si la red crece mucho | — | ✘ la matriz crece al cuadrado | ✔ |

### 3.2 Aspecto 2 – Comunicación entre sedes

| Criterio | Requerimiento | 2-A. Intermediario de mensajes | 2-B. HTTP directo | 2-C. Coordinador central |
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

### 4.1 Aspecto 1 – Se selecciona la solución 1-A: matriz de adyacencia

1. El enunciado (RNF 8) exige representar la red con una matriz de adyacencia, y es la única opción que lo cumple.
2. Con 13 ubicaciones y 15 rutas, la matriz ocupa 169 enteros: el costo de memoria es irrelevante y la consulta
   directa `tiempos[i][j]` simplifica Dijkstra y la validación de rutas.
3. Dijkstra con búsqueda lineal del menor es O(n²) = unos 169 pasos por cálculo, sin estructuras auxiliares ni
   montículo.

Se acepta como costo que la memoria crece con el cuadrado de las ubicaciones. Si la red creciera a cientos de
ubicaciones, habría que reevaluar las listas de adyacencia con un montículo propio.

### 4.2 Aspecto 2 – Se selecciona la solución 2-A: intermediario de mensajes (RabbitMQ) con reserva en dos fases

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

### 5.1 Aspecto 1 – Red de distribución

#### 5.1.1 Clases

```mermaid
classDiagram
    class GrafoDistribucion {
        -String[] ubicaciones
        -int[][] tiempos
        +cargar(Path) GrafoDistribucion
        +ubicaciones() String[]
        +esAlcanzable(origen, destino) boolean
        +caminoMinimo(origen, destino) Camino
        +planificar(sede, destinos) Recorrido
    }
    class Camino {
        +String[] ubicaciones
        +long minutos
    }
    class Recorrido {
        +Camino[] tramos
        +String[] destinosInalcanzables
        +long minutosTotales
    }
    class ValidadorRuta {
        <<interface>>
        +esAlcanzable(codigoSede, destino) boolean
    }
    class ValidadorRutaGrafo
    GrafoDistribucion ..> Camino
    GrafoDistribucion ..> Recorrido
    ValidadorRuta <|.. ValidadorRutaGrafo
    ValidadorRutaGrafo --> GrafoDistribucion
```

`ValidadorRuta` es una interfaz (Strategy): `GestorPedidos` valida el destino sin saber cómo se guarda la red.

#### 5.1.2 Carga del grafo

`cargar` lee `datos/rutas.json` (lector propio, sin librerías), recoge las ubicaciones en el orden en que aparecen,
reserva la matriz `n × n` y escribe cada ruta en las dos celdas simétricas. Se rechazan: el JSON que no es un
arreglo, rutas sin origen, destino o tiempo, tiempos cero o negativos y dos tiempos distintos para la misma ruta.

#### 5.1.3 Dijkstra y planificación del recorrido

```mermaid
flowchart TD
    A[planificar: sede y destinos pendientes] --> B[Dijkstra desde la posición actual]
    B --> C{hay pendiente alcanzable?}
    C -- no --> F[el resto queda como inalcanzable]
    C -- si --> D[elegir el pendiente de menor tiempo]
    D --> E[agregar el tramo, sumar minutos y moverse a ese destino]
    E --> B
    F --> G[devolver tramos, inalcanzables y minutos totales]
```

- Dijkstra guarda tres arreglos: `distancias` (infinito si no se alcanza), `anterior` (para reconstruir el camino) y
  `sinVisitar`. En cada paso toma la ubicación sin visitar de menor distancia y relaja sus vecinos recorriendo la
  fila de la matriz.
- `planificar` vuelve a ejecutar Dijkstra tras cada entrega, porque el punto de partida cambia (RF-09).
- Los destinos repetidos se marcan una sola vez, así que los pedidos al mismo destino quedan en un solo tramo (RF-16).
- Un destino igual a la sede cuesta 0 minutos; un destino que Dijkstra no alcanza se devuelve en
  `destinosInalcanzables` sin interrumpir el recorrido (RNF-15).

Ejemplo real: desde SJO con pendientes Guápiles, Turrialba y Cartago, el recorrido es SJO→Cartago (45 min),
Cartago→Turrialba (60 min) y Turrialba→Guápiles (80 min): 185 minutos en total.

#### 5.1.4 Cómo se usa en el sistema

- Al registrar un pedido, `ValidadorRutaGrafo` consulta `esAlcanzable`; si no hay ruta, el pedido se rechaza y se
  liberan sus reservas (RF-07).
- Por consola y por la API web (`/api/pedidos/...`) se calcula el recorrido de los pendientes y se marcan como
  entregados con su tiempo (RF-09).
- Las salidas programadas a las 11:00 y 15:00 (hora de Costa Rica) las calcula `NodoSede.proximaSalida` (RF-10). Las horas se pueden cambiar al arrancar la sede con `--salidas HH:mm,HH:mm`, para probar una salida sin esperar a la hora real; la sede imprime al iniciar cuándo será su próxima salida.

---

### 5.2 Aspecto 2 – Comunicación entre sedes

#### 5.2.1 Arquitectura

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

#### 5.2.2 Topología en RabbitMQ

| Elemento | Tipo | Uso |
|---|---|---|
| `convitec.sedes` | exchange `direct`, clave = código de sede | `RESERVAR`, `RESPUESTA_RESERVA`, `CONFIRMAR`, `LIBERAR` |
| `convitec.sync` | exchange `fanout` | `SYNC`, `SYNC_SOLICITUD` |
| `convitec.sede.<SEDE>` | cola durable, una por sede | enlazada a ambos exchanges |

#### 5.2.3 Mensajes

| Tipo | Ruta | Efecto en quien lo recibe |
|---|---|---|
| `SYNC` | a todas | actualiza su copia de la disponibilidad global del producto |
| `SYNC_SOLICITUD` | a todas | vuelve a publicar su inventario (se envía al arrancar) |
| `RESERVAR` | a la sede dueña | aplica `Inventario.reservar` (todo o nada) y responde |
| `RESPUESTA_RESERVA` | a quien reservó | despierta la espera con ese id de correlación |
| `CONFIRMAR` | a la sede dueña | la reserva pasa a venta |
| `LIBERAR` | a la sede dueña | se devuelven las unidades reservadas |

#### 5.2.4 Reserva en dos fases de un pedido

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

#### 5.2.5 Estados de un pedido

```mermaid
stateDiagram-v2
    [*] --> EN_PROCESO : se registra
    EN_PROCESO --> PENDIENTE : reservas confirmadas y ruta válida
    EN_PROCESO --> RECHAZADO : reserva fallida o sin ruta
    PENDIENTE --> ENTREGADO : recorrido de entrega
```

Si la sede se cierra con un pedido en `EN_PROCESO`, al reiniciar `recuperarPedidosInterrumpidos()` termina el
trabajo (reenvía confirmaciones o libera reservas), de modo que ninguna reserva queda colgada.

---

### 5.3 Cómo se atiende cada criterio de seguridad, costo y contexto

| ID | Decisión de diseño |
|---|---|
| RNS-01 | El servidor web escucha solo en `127.0.0.1`. El usuario `guest` de RabbitMQ solo funciona desde la misma máquina, así que para varias computadoras se crea un usuario propio con clave (pasos en el README, `--usuario` y `--clave`). |
| RNS-02 | Ids únicos por mensaje, decorador anti duplicados persistido, colas y mensajes durables, `ack` manual solo después de procesar, y recuperación de pedidos interrumpidos al reiniciar. |
| RNS-03 | Solo software libre. Cada sede corre en una computadora común; el intermediario puede estar en cualquiera de ellas. |
| RNS-04 | Solo se envía un mensaje cuando cambia el inventario (sin consultas periódicas entre sedes). El recorrido de entrega prioriza el destino más cercano con Dijkstra para reducir el tiempo de traslado. |
| RNS-05 | Pantallas y mensajes en español, montos en colones (`₡`), salidas programadas en hora de Costa Rica y un menú de pantallas simple. |

### 5.4 Otras decisiones que sostienen el diseño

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

`mvn test` ejecuta 183 pruebas sin fallos ni errores. Las que sustentan este diseño:

| Requerimiento | Evidencia |
|---|---|
| RF-04, RNF-09 | `ServicioMensajeriaTest` (15 pruebas): sincronización, reserva remota, confirmación, liberación, mensajes mal formados y sedes que no responden. |
| RNS-02 | `TransporteSinDuplicadosTest` y `ServicioMensajeriaTest`: un `RESERVAR` repetido después de confirmar no vuelve a apartar unidades. `CodecMensajeTest`: mensajes inválidos se rechazan. |
| RF-05, RF-06, RF-07, RF-08 | `GestorPedidosTest` (21 pruebas): varios productos, rechazo por destino inalcanzable con liberación de reservas, historial y pendientes. |
| RNF-10 | `PersistenciaPedidosTest`, `PersistenciaInventarioTest`: guardar, reiniciar y recuperar; recuperación de pedidos interrumpidos. |
| RF-01, RF-02, RF-03, RNF-05 | `InventarioGlobalTest`, `InventarioTest`, `ReservasTest`, `ArbolAVLTest`. |
| RF-07, RF-09, RF-15, RF-16, RNF-06, RNF-15 | `GrafoDistribucionTest` (26 pruebas): carga de las 13 ubicaciones y 15 rutas, rutas inválidas o contradictorias, camino mínimo (SJO→Cartago 45 min, SJO→LIM 180 min por Turrialba), grafo no dirigido, LIB aislada salvo Cañas, planificación del más cercano con recálculo (185 min), destinos repetidos, destino igual al origen, inalcanzables y ubicaciones desconocidas. |
| RNF-06 (validación de rutas) | `ValidadorRutaGrafoTest`. |
| RF-10 | `NodoSedeSalidasTest`: antes de las 11:00, entre las 11:00 y las 15:00, después de las 15:00, justo en cada hora, cambio de día y de año, y horas personalizadas. `ConfiguracionSedeTest`: lectura y validación de `--salidas`. |
| RF-11, RF-12, RF-13 | `EstadisticasVentasTest` (10) y `WebVentasTest` (8): producto estrella por ingresos aunque venda menos unidades, empates, rendimiento con traslado de 0 minutos, cantidad inválida. |
| RF-14, RNF-02 | `ServidorWebTest`, `WebPedidosTest`, `WebVentasTest`: rutas, métodos y códigos de respuesta (200, 400, 404, 405, 500). |

Los casos especiales de RNF-07 están cubiertos así: colecciones vacías (sin ventas, sin pedidos), elementos
inexistentes (producto o pedido que no existe), duplicados (mensajes repetidos, empates de ingresos) y destinos
inalcanzables (pedido rechazado con liberación de reservas).

### 6.2 Pruebas con RabbitMQ real y por consola

- Con dos sedes en la misma computadora, SJO registró un pedido con ALA como sede proveedora: el inventario de
  ALA bajó de 5 a 3 unidades y quedó con 0 reservadas.
- Con dos sedes en terminales separadas (LIB y SJO) se probó la comunicación por mensajes entre ellas.
- Un destino inalcanzable provocó el rechazo del pedido y la liberación de sus reservas.
- Por consola, un pedido de SJO a Cartago se marcó como entregado en 45 minutos y salió de la lista de pendientes.

### 6.3 Resumen frente a los requerimientos

| Requerimientos | Estado |
|---|---|
| RF-01 a RF-09, RF-11 a RF-14 | Validados con pruebas automatizadas y pruebas manuales. |
| RF-10 (salidas a las 11:00 y 15:00) | El cálculo de la próxima salida se valida con pruebas unitarias (`NodoSedeSalidasTest`). Las horas son configurables con `--salidas`, así que una salida se puede probar a mano arrancando la sede con una hora cercana; **pendiente** registrar esa observación. |
| RNF-01 a RNF-07, RNF-09 a RNF-15 | Validados. |
| RNF-08 (varias computadoras) | Validado con varias sedes en una computadora; **pendiente** la prueba en al menos dos computadoras, incluida Liberia. |
| RNS-01 a RNS-05 | Atendidos en el diseño (sección 5.3). RNS-01 con la prueba entre computadoras todavía pendiente. |
| RNS-06, RNS-07 | No aplican. |

### 6.4 Limitaciones conocidas

- El intermediario es un componente compartido: si RabbitMQ no está disponible, las reservas entre sedes fallan
  (devuelven `false`) y los pedidos que las necesiten se rechazan. Los pedidos y el inventario locales siguen
  funcionando.
- Los códigos de producto no pueden contener comas (las listas de una reserva viajan separadas por coma).
- La disponibilidad global es una copia sincronizada por mensajes y puede estar levemente desactualizada; la
  reserva siempre la decide la sede dueña del producto.

---

## Referencias

- Enunciado del Proyecto 2 ConviTEC, CE1103 Algoritmos y Estructuras de Datos 1, Instituto Tecnológico de Costa Rica, 2026.
- Cormen, T., Leiserson, C., Rivest, R. y Stein, C. *Introduction to Algorithms* (Dijkstra y representaciones de grafos: matriz y listas de adyacencia). MIT Press.
- Sedgewick, R. y Wayne, K. *Algorithms*, 4.ª ed. (grafos ponderados y caminos mínimos). Addison-Wesley.
- RabbitMQ. Documentación oficial de exchanges, colas durables y confirmaciones manuales (`ack`): https://www.rabbitmq.com/docs
- Gamma, E., Helm, R., Johnson, R. y Vlissides, J. *Design Patterns* (Strategy, Decorator y Observer). Addison-Wesley.
- Documento del grupo sobre la representación del grafo de distribución (matriz y listas de adyacencia), integrado en las secciones 2.1, 3.1 y 4.1.

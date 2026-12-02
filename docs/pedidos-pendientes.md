# Módulo de pedidos: lo que falta para integrarlo

Responsable: persona 3 (gestión de pedidos), paquete `convitec.pedidos`, rama `feature/gestion-pedidos`.

El módulo ya funciona de punta a punta con el inventario (persona 1) y la mensajería (persona 2), y está probado con
`RedMemoria`. Lo que depende de módulos que todavía no existen quedó detrás de una interfaz o de un método listo para que
lo llamen. Este documento dice **qué falta, de quién depende y exactamente qué hay que llamar o escribir**.

> **Estado al 1 de diciembre:** Marco resolvió los puntos 1, 2, 3, 5 y 7 (grafo en `convitec.distribucion`,
> `datos/rutas.json` con los códigos de sede como vértices, `ValidadorRutaGrafo`, entregas en la consola y el gestor creado
> en `NodoSede`). El punto 4 (`ubicaciones()`) y las vistas de pedidos del punto 8 quedaron hechos en
> `feature/web-pedidos`. La consola usa el tiempo **acumulado desde la salida** para cada pedido (punto 6); falta que la
> persona de ventas lo confirme para "peores pedidos".

| # | Pendiente | Depende de | Bloquea |
|---|---|---|---|
| 1 | Grafo en el layout de Maven, con paquete | Persona 4 | Validar rutas de verdad |
| 2 | Archivo `datos/rutas.json` | Persona 4 | Validar rutas de verdad |
| 3 | Equivalencia código de sede ↔ nombre en el grafo | Persona 4 (o equipo) | Validar rutas de verdad |
| 4 | Lista de ubicaciones para el formulario | Persona 4 | Formulario de pedido |
| 5 | Llamar a pedidos desde el recorrido de entregas | Persona 4 | Entregas y ventas |
| 6 | Acordar qué minutos se guardan en cada pedido | Personas 4 y 5 | "Peores pedidos" |
| 7 | Crear el gestor en el `main` de la aplicación | Quien haga el `main` | Usar pedidos en la sede real |
| 8 | Vistas web de pedidos | Persona 5 | Interfaz |
| 9 | `Json` del inventario ahora es pública | Persona 1 (avisar) | Nada; ya está hecho en esta rama |

---

## Persona 4: distribución y rutas

### 1. Mover el grafo a Maven
`ConviTEC-Distribucion/GrafoDistribucion.java` está fuera de `src/main/java` y sin `package`, así que ningún módulo lo
puede importar y `mvn` no lo compila. Hay que moverlo a `src/main/java/convitec/distribucion/` y agregar
`package convitec.distribucion;` al inicio (también a `DemoDistribucion`).

### 2. Archivo de rutas
No hay JSON de rutas en el repo. Hay que agregar `datos/rutas.json` con las 15 rutas del enunciado.
Ojo: el lector actual acepta **exactamente** los campos `origen`, `destino` y `tiempo`. Si el archivo trae el id de la
ruta (`"ruta": "R01"`, como en la tabla del enunciado) la carga falla.

### 3. Código de sede ↔ nombre en el grafo
El inventario y la mensajería usan `LIB`, `ALA`, `SJO`, `LIM`; el grafo usa los nombres del JSON (`"Liberia"`,
`"San José"`, ...). Pedidos solo necesita traducir el código de **su** sede. Cuando 1–3 estén listos, crear esta clase
y usarla en lugar de `ValidadorRutaPendiente`:

```java
package convitec.pedidos;

import convitec.distribucion.GrafoDistribucion;

/** Valida rutas con el grafo real. */
public final class ValidadorRutaGrafo implements ValidadorRuta {

    private final GrafoDistribucion grafo;
    private final String[] codigos;   // {"LIB", "ALA", "SJO", "LIM"}
    private final String[] nombres;   // {"Liberia", "Alajuela", "San José", "Limón"}

    public ValidadorRutaGrafo(GrafoDistribucion grafo, String[] codigos, String[] nombres) {
        this.grafo = grafo;
        this.codigos = codigos.clone();
        this.nombres = nombres.clone();
    }

    @Override
    public boolean esAlcanzable(String codigoSede, String destino) {
        for (int i = 0; i < codigos.length; i++) {
            if (codigos[i].equals(codigoSede)) {
                return grafo.esAlcanzable(nombres[i], destino); // lanza IllegalArgumentException si no existe
            }
        }
        throw new IllegalArgumentException("Sede sin ubicación en el grafo: " + codigoSede);
    }
}
```

Como las sedes pueden cambiar en la defensa, conviene que la equivalencia venga de un archivo o de la línea de comandos
(por ejemplo `--ubicaciones LIB=Liberia,ALA=Alajuela,...`), no fija en el código.

### 4. Ubicaciones para el formulario
`GrafoDistribucion` no tiene un método público que devuelva las ubicaciones. La interfaz web lo necesita para el
selector de punto de entrega. Sugerencia: `public String[] ubicaciones()` que devuelva una copia del arreglo.

### 5. Qué llamar de pedidos en el recorrido
El recorrido de una salida (11:00 a.m. o 3:00 p.m.) usa estos métodos de `GestorPedidos`:

```java
String[] destinos = pedidos.destinosPendientes();              // sin repetir
GrafoDistribucion.Recorrido recorrido = grafo.planificar(nombreSede, destinos);

long acumulado = 0;
for (GrafoDistribucion.Camino tramo : recorrido.tramos()) {
    acumulado += tramo.minutos();
    String parada = tramo.ubicaciones()[tramo.ubicaciones().length - 1];
    for (Pedido pedido : pedidos.pendientesHacia(parada)) {   // se entregan juntos en la misma visita
        pedidos.marcarEntregado(pedido.id(), acumulado);       // ver el punto 6
    }
}
// recorrido.minutosTotales() es el tiempo final del recorrido
```

- `marcarEntregado` pasa el pedido a `ENTREGADO`, le pone la fecha y los minutos, y lo saca de pendientes. **No vuelve
  a descontar inventario**: eso ya pasó al aceptar el pedido.
- Lanza `IllegalArgumentException` si el pedido no existe o los minutos son negativos, e `IllegalStateException` si no
  estaba pendiente.
- `recorrido.destinosInalcanzables()` debería venir vacío, porque pedidos rechaza los destinos sin ruta al registrarlos.
  Si no viene vacío (por ejemplo, porque se cambió el grafo), esos pedidos se quedan pendientes.

### 6. Qué minutos se guardan en cada pedido (acordar con la persona 5)
"Peores pedidos" usa `rendimiento = monto / minutos de traslado`. Pedidos guarda el número que le pasen a
`marcarEntregado` y calcula `Pedido.rendimiento()`. Hay que decidir cuál es:

- **Acumulado desde la salida** (el ejemplo de arriba): cuánto viajó el pedido hasta llegar. Es lo que recomiendo.
- **Solo el tramo de la última parada**: penaliza menos a los pedidos lejanos.

Un pedido con destino en la misma sede tiene 0 minutos y rendimiento infinito, así que nunca queda entre los peores.

---

## Quien haga el `main` de la aplicación (hoy no está asignado)

### 7. Crear el gestor de pedidos
Va en el mismo proceso que el inventario y la mensajería, **después** de `mensajeria.iniciar()`:

```java
Inventario inventario = new Inventario(config.sedes(), config.sede(), config.carpetaDatos());
// ... importar semilla, crear transporte ...
ServicioMensajeria mensajeria = new ServicioMensajeria(inventario, transporte, config.timeoutMs());
mensajeria.iniciar();

ValidadorRuta rutas = new ValidadorRutaPendiente();       // cambiar por ValidadorRutaGrafo (punto 3)
GestorPedidos pedidos = new GestorPedidos(inventario, mensajeria, rutas, config.carpetaDatos());
pedidos.recuperarPedidosInterrumpidos();                  // termina lo que quedó a medias si la sede se cayó
```

`ValidadorRutaPendiente` acepta cualquier destino y deja un `WARNING` con la palabra PENDIENTE en el registro. Sirve
para probar mientras tanto, pero **no se puede usar en la defensa**: aceptaría un pedido de Liberia hacia Limón.

---

## Persona 5: interfaz web y ventas

### 8. Qué usar de pedidos en cada vista

| Vista / operación | Llamada | Notas |
|---|---|---|
| Realizar un pedido | `registrarPedido(destino, codigos[], cantidades[])` | Devuelve `ResultadoPedido`: `aceptado()`, `mensaje()` (listo para mostrar), `pedido()` |
| Historial de pedidos | `historial()` | Todos los estados, en orden de registro |
| Pedidos pendientes | `pendientes()` | Productos, cantidades y destino en `lineas()` y `destino()` |
| Historial de ventas | `entregados()` | Cada pedido entregado es una venta: `lineas()`, `fechaEntrega()`, `monto()` |
| Producto estrella | `entregados()` → sumar `linea.subtotal()` por `linea.codigo()` | Con estructuras propias, sin `Map` |
| Peores pedidos | `entregados()` → ordenar por `rendimiento()` ascendente | Ordenamiento propio, sin `sort()` |
| Buscar un pedido | `buscar(id)` | `null` si no existe |

- Entradas inválidas (sin productos, cantidad ≤ 0, producto inexistente, destino vacío) lanzan
  `IllegalArgumentException` con el mensaje en español; mostrarlo tal cual.
- `registrarPedido` puede tardar hasta el `--timeout` (5 s) si otra sede no responde.
- Todo lo que devuelve el gestor son copias: la vista no puede modificar los pedidos por accidente.

---

## Persona 1: inventario

### 9. `Json` ahora es pública
Para guardar `pedidos.json` con el mismo formato y no copiar las 280 líneas del lector, en esta rama se cambió
`convitec.inventario.Json` de privada del paquete a pública (solo la visibilidad de la clase y de los métodos que se
usan; la lógica no cambió). Si la persona 1 prefiere otra solución, se puede mover a un paquete común como
`convitec.util`.

---

## Limitaciones conocidas del módulo

- La copia del inventario global puede estar desactualizada. Si una sede elegida ya no tiene existencias, su reserva
  falla y el pedido se rechaza completo (no se intenta con otra sede).
- `registrarPedido` atiende un pedido a la vez por sede (`synchronized`). Con pocos dependientes por sede es suficiente.
- El número de pedido tiene 6 dígitos por sede (`SJO-000001` a `SJO-999999`). Después de eso el historial dejaría de
  salir en orden.
- Cada cambio reescribe `pedidos.json` completo, igual que el inventario. Con cientos de pedidos toma milisegundos.

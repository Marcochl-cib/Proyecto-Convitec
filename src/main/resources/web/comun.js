// Barra superior y utilidades compartidas por todas las pantallas.
// Para agregar una pantalla: crear el .html, incluir este script y sumar su enlace en PANTALLAS.
const PANTALLAS = [
    ["/", "Inicio"],
    ["/inventario.html", "Inventario local"],
    ["/catalogo.html", "Catálogo global"],
    ["/entrada.html", "Entrada"],
    ["/pedido-nuevo.html", "Nuevo pedido"],
    ["/pedidos.html", "Pedidos"],
    ["/distribucion.html", "Entregas"],
    ["/ventas.html", "Ventas"],
];
const PENDIENTES = [];

// Promesa con {codigo, sedes} de esta sede; la usan las pantallas que la necesiten.
const sedeActual = fetch("/api/sede")
    .then(r => r.json())
    .then(datos => ({ codigo: datos[0].codigo, sedes: datos[0].sedes.split(",") }));

function colones(monto) {
    return "₡" + Number(monto).toLocaleString("es-CR");
}

function celda(fila, texto, clase) {
    const td = fila.insertCell();
    td.textContent = texto;
    if (clase) td.className = clase;
    return td;
}

function pastillaDisponible(td, disponible) {
    if (disponible > 5) {
        td.textContent = disponible;
        return;
    }
    const p = document.createElement("span");
    p.className = "pastilla " + (disponible === 0 ? "agotado" : "poco");
    p.textContent = disponible === 0 ? "Agotado" : disponible;
    td.replaceChildren(p);
}

function pintarBarra() {
    const barra = document.createElement("header");
    barra.className = "barra";
    const marca = document.createElement("span");
    marca.className = "marca";
    marca.textContent = "ConviTEC";
    const sede = document.createElement("span");
    sede.className = "pastilla sede";
    sede.textContent = "Sede …";
    const nav = document.createElement("nav");
    for (const [ruta, nombre] of PANTALLAS) {
        const a = document.createElement("a");
        a.href = ruta;
        a.textContent = nombre;
        if (location.pathname === ruta) {
            a.className = "activo";
            a.setAttribute("aria-current", "page");
        }
        nav.append(a);
    }
    for (const nombre of PENDIENTES) {
        const s = document.createElement("span");
        s.textContent = nombre;
        s.title = "Pendiente";
        nav.append(s);
    }
    barra.append(marca, sede, nav);
    document.body.prepend(barra);
    sedeActual.then(s => { sede.textContent = "Sede " + s.codigo; document.title += " · " + s.codigo; })
        .catch(() => { sede.textContent = "Sin conexión"; });
}

pintarBarra();

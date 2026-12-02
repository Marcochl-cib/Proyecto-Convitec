package convitec.web;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import convitec.inventario.Inventario;
import com.sun.net.httpserver.HttpExchange;
import convitec.inventario.Json;

public final class ServidorWeb {
       public static void main(String[] args) throws IOException {
              iniciar(8080, "SJO");
       }
       public static HttpServer iniciar(int puerto, String sede) throws IOException {
              return iniciar(puerto, sede, null);
       }
       public static HttpServer iniciar(int puerto, String sede, Inventario inventario)
       throws IOException {
       
              String sedeHtml = sede.replace("&", "&amp;")
                     .replace("<", "&lt;")
                     .replace(">", "&gt;");
              HttpServer servidor = HttpServer.create(
                     new InetSocketAddress("127.0.0.1", puerto), 0);
        servidor.createContext("/", intercambio -> {
            byte[] pagina = """
                    <!doctype html>
                    <html lang="es">
                    <head>
                        <meta charset="utf-8">
                        <title>ConviTEC</title>
                    </head>
                    <body>
                        <h1>ConviTEC</h1>
                        <p>Sede %s</p>
                    </body>
                    </html>
                   """.formatted(sedeHtml).getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().set(
                    "Content-Type", "text/html; charset=UTF-8");
            intercambio.sendResponseHeaders(200, pagina.length);

            try (var salida = intercambio.getResponseBody()) {
                salida.write(pagina);
            }
        });
       if (inventario != null) {
              servidor.createContext("/api/inventario/local",
                                     intercambio -> responderInventarioLocal(intercambio, inventario));
        }

        servidor.createContext("/inventario.html", intercambio -> {
            try {
                if (!"/inventario.html".equals(intercambio.getRequestURI().getPath())) {
                    intercambio.sendResponseHeaders(404, -1);
                    return;
                }
                if (!"GET".equals(intercambio.getRequestMethod())) {
                    intercambio.getResponseHeaders().set("Allow", "GET");
                    intercambio.sendResponseHeaders(405, -1);
                    return;
                }

                try (var archivo = ServidorWeb.class.getResourceAsStream("/web/inventario.html")) {
                    if (archivo == null) {
                        intercambio.sendResponseHeaders(404, -1);
                        return;
                    }

                    byte[] pagina = archivo.readAllBytes();
                    intercambio.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                    intercambio.sendResponseHeaders(200, pagina.length);
                    intercambio.getResponseBody().write(pagina);
                }
            } finally {
                intercambio.close();
            }
        });

        servidor.start();
              
        System.out.println("ConviTEC disponible en http://127.0.0.1:" + puerto + "/");
        return servidor;
    }
       private static void responderInventarioLocal(HttpExchange intercambio, Inventario inventario)
            throws IOException {
        try {
            if (!"/api/inventario/local".equals(intercambio.getRequestURI().getPath())) {
                intercambio.sendResponseHeaders(404, -1);
                return;
            }
            if (!"GET".equals(intercambio.getRequestMethod())) {
                intercambio.getResponseHeaders().set("Allow", "GET");
                intercambio.sendResponseHeaders(405, -1);
                return;
            }

            Json.Escritor json = new Json.Escritor();
            for (var fila : inventario.consultarLocal()) {
                var producto = fila.producto();
                json.objeto()
                        .campo("codigo", producto.codigo())
                        .campo("nombre", producto.nombre())
                        .campo("precio", producto.precio())
                        .campo("existencias", fila.existencias())
                        .campo("reservado", fila.reservado())
                        .campo("disponible", fila.disponible());
            }

            byte[] respuesta = json.terminar().getBytes(StandardCharsets.UTF_8);
            intercambio.getResponseHeaders().set("Content-Type", "application/json; charset=UTF-8");
            intercambio.sendResponseHeaders(200, respuesta.length);
            intercambio.getResponseBody().write(respuesta);
        } finally {
            intercambio.close();
        }
    }
}

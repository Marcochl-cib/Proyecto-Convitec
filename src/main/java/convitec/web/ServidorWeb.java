package convitec.web;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

public final class ServidorWeb {

       public static void main(String[] args) throws IOException {
           iniciar(8080);
       }
       public static HttpServer iniciar(int puerto) throws IOException {
              return iniciar(puerto, "SJO");
       }
       public static HttpServer iniciar(int puerto, String sede) throws IOException {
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
        servidor.start();
        System.out.println("ConviTEC disponible en http://127.0.0.1:" + puerto + "/");
        return servidor;
    }
}

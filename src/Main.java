import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;

public class Main {
    private static final String HTML = "text/html; charset=utf-8";
    private static final int MAX_NAME_LENGTH = 60;
    private static final Map<String, String> NOTICES = Map.of(
            "created", "Customer added.", "updated", "Customer updated.", "deleted", "Customer deleted.");

    private final CustomerStore store;
    private final String stylesheet;

    private Main(CustomerStore store, String stylesheet) {
        this.store = store;
        this.stylesheet = stylesheet;
    }

    public static void main(String[] args) throws IOException {
        int port = args.length == 0 ? 8080 : Integer.parseInt(args[0]);
        var file = Path.of(System.getProperty("customers.file", "data/customers.properties"));
        var app = new Main(new CustomerStore(file), Files.readString(Path.of("src/style.css")));

        var server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        // A single worker serializes reads and writes to the local file.
        server.setExecutor(Executors.newSingleThreadExecutor());
        server.createContext("/", app::handle);
        server.start();

        System.out.println("[" + LocalDateTime.now().withNano(0) + "] Customer Directory started successfully.");
        System.out.println("Java " + Runtime.version());
        System.out.println("Listening on http://127.0.0.1:" + server.getAddress().getPort() + "/");
        System.out.println("Storage: " + file);
        System.out.println("Press Ctrl+C to stop.");
    }

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            if (method.equals("GET") && path.equals("/")) {
                var query = fields(exchange.getRequestURI().getRawQuery());
                String notice = NOTICES.getOrDefault(query.getOrDefault("status", ""), "");
                send(exchange, 200, HTML, page(query.getOrDefault("edit", ""), notice));
                return;
            }
            if (method.equals("GET") && path.equals("/style.css")) {
                send(exchange, 200, "text/css; charset=utf-8", stylesheet);
                return;
            }
            if (path.equals("/customers/create") || path.equals("/customers/update")
                    || path.equals("/customers/delete")) {
                if (!method.equals("POST")) {
                    exchange.getResponseHeaders().set("Allow", "POST");
                    send(exchange, 405, HTML, message("Method not allowed."));
                    return;
                }
                try {
                    change(exchange, path);
                } catch (IllegalArgumentException ex) {
                    send(exchange, 400, HTML, message("Check the customer ID and enter both names (up to 60 characters each)."));
                } catch (IOException ex) {
                    System.err.println("Could not save customers: " + ex.getMessage());
                    send(exchange, 500, HTML, message("The customer file could not be saved."));
                }
                return;
            }
            send(exchange, 404, HTML, message("Page not found."));
        }
    }

    private void change(HttpExchange exchange, String path) throws IOException {
        byte[] body = exchange.getRequestBody().readNBytes(4097);
        if (body.length > 4096) {
            send(exchange, 413, HTML, message("The submitted form is too large."));
            return;
        }
        var form = fields(new String(body, StandardCharsets.UTF_8));
        String status;
        boolean found = true;
        switch (path) {
            case "/customers/create" -> {
                store.create(name(form, "firstName"), name(form, "lastName"));
                status = "created";
            }
            case "/customers/update" -> {
                found = store.update(id(form), name(form, "firstName"), name(form, "lastName"));
                status = "updated";
            }
            case "/customers/delete" -> {
                found = store.delete(id(form));
                status = "deleted";
            }
            default -> throw new IllegalStateException("Unknown customer route");
        }
        if (!found) {
            send(exchange, 404, HTML, message("Customer not found."));
            return;
        }
        exchange.getResponseHeaders().set("Location", "/?status=" + status);
        exchange.sendResponseHeaders(303, -1);
    }

    private String page(String editId, String notice) throws IOException {
        var customers = store.list();
        var selected = customers.stream()
                .filter(customer -> Long.toString(customer.id()).equals(editId))
                .findFirst().orElse(null);
        var rows = new StringBuilder();
        for (var customer : customers) {
            rows.append("""
                    <tr><td class="id">#%d</td><td>%s %s</td><td class="actions">
                      <a class="action" href="/?edit=%d#editor">Edit</a>
                      <form method="post" action="/customers/delete">
                        <input type="hidden" name="id" value="%d">
                        <button class="action danger" type="submit">Delete</button>
                      </form>
                    </td></tr>
                    """.formatted(customer.id(), escape(customer.firstName()), escape(customer.lastName()),
                    customer.id(), customer.id()));
        }
        if (customers.isEmpty()) {
            rows.append("<tr><td colspan='3'>No customers yet.</td></tr>");
        }

        boolean editing = selected != null;
        return layout("""
                <header class="masthead"><div class="wrap">First Java CRUD</div></header>
                <main class="wrap">
                  <h1>Customer Directory</h1>
                  <div class="workspace">
                    <section class="panel" aria-labelledby="customers">
                      <div class="panel-title"><h2 id="customers">Customers</h2><span>%d records</span></div>
                      <table>
                        <thead><tr><th scope="col">ID</th><th scope="col">Name</th><th scope="col">Actions</th></tr></thead>
                        <tbody>%s</tbody>
                      </table>
                    </section>
                    <section class="panel editor" id="editor">
                      <h2>%s</h2>
                      <form method="post" action="/customers/%s">
                        %s
                        <label for="first-name">First name</label>
                        <input id="first-name" name="firstName" required maxlength="%d" value="%s">
                        <label for="last-name">Last name</label>
                        <input id="last-name" name="lastName" required maxlength="%d" value="%s">
                        <div class="form-actions"><button class="primary" type="submit">%s</button>%s</div>
                      </form>
                      %s
                    </section>
                  </div>
                </main>
                """.formatted(customers.size(), rows, editing ? "Edit customer" : "Add customer",
                editing ? "update" : "create",
                editing ? "<input type='hidden' name='id' value='" + selected.id() + "'>" : "",
                MAX_NAME_LENGTH, editing ? escape(selected.firstName()) : "",
                MAX_NAME_LENGTH, editing ? escape(selected.lastName()) : "",
                editing ? "Save changes" : "Add customer",
                editing ? "<a class='action' href='/'>Cancel</a>" : "",
                notice.isEmpty() ? "" : "<p class='notice' role='status'>" + notice + "</p>"));
    }

    private static long id(Map<String, String> form) {
        return Long.parseLong(form.getOrDefault("id", ""));
    }

    private static String name(Map<String, String> form, String field) {
        String value = form.getOrDefault(field, "").strip();
        if (value.isEmpty() || value.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Invalid name");
        }
        return value;
    }

    private static Map<String, String> fields(String encoded) {
        var result = new HashMap<String, String>();
        if (encoded != null && !encoded.isEmpty()) {
            for (String field : encoded.split("&")) {
                String[] pair = field.split("=", 2);
                result.put(URLDecoder.decode(pair[0], StandardCharsets.UTF_8),
                        pair.length == 2 ? URLDecoder.decode(pair[1], StandardCharsets.UTF_8) : "");
            }
        }
        return result;
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    private static String message(String text) {
        return layout("<main class='wrap'><h1>" + escape(text)
                + "</h1><a href='/'>Return to customers</a></main>");
    }

    private static String layout(String body) {
        return """
                <!doctype html>
                <html lang="en">
                  <head>
                    <meta charset="utf-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1">
                    <title>Customer Directory</title>
                    <link rel="stylesheet" href="/style.css">
                  </head>
                  <body>%s</body>
                </html>
                """.formatted(body);
    }

    private static void send(HttpExchange exchange, int status, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }
}

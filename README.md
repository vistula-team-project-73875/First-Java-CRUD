# First-Java-CRUD

A Java customer directory for practising Git and GitHub. The browser interface lets you create, view, edit, and delete customers.

## Run locally

Install a JDK (Java 17 or newer). From the repository directory, compile and start the application.

```sh
javac --release 17 -d build src/*.java
java -cp build Main
```

Open [the customer directory](http://127.0.0.1:8080/). Use **Add customer** to add a record, **Edit** to update a record, and **Delete** to remove a record. Stop the server with Ctrl+C. To use a different port, run `java -cp build Main 8081`.

## Project structure

- `src/Main.java` starts the Java HTTP server, routes requests, and renders the HTML.
- `src/CustomerStore.java` reads and writes customer records. On first run it creates three sample records in `data/customers.properties`. Changes persist across restarts.
- `src/style.css` styles the browser interface.
- `doc/` contains screenshots of the local demonstration.

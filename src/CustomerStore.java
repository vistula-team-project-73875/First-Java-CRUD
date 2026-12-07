import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Properties;

final class CustomerStore {
    record Customer(long id, String firstName, String lastName) {}

    private final Path file;

    CustomerStore(Path file) throws IOException {
        this.file = file.toAbsolutePath();
        Files.createDirectories(this.file.getParent());
        if (Files.notExists(this.file)) {
            var initial = new Properties();
            put(initial, new Customer(1, "Maya", "Chen"));
            put(initial, new Customer(2, "Leon", "Rivera"));
            put(initial, new Customer(3, "Nora", "Patel"));
            initial.setProperty("nextId", "4");
            save(initial);
        }
    }

    List<Customer> list() throws IOException {
        var data = load();
        var customers = new ArrayList<Customer>();
        for (String key : data.stringPropertyNames()) {
            if (key.endsWith(".firstName")) {
                long id = Long.parseLong(key.substring(0, key.indexOf('.')));
                customers.add(new Customer(id, data.getProperty(key), data.getProperty(id + ".lastName")));
            }
        }
        customers.sort(Comparator.comparingLong(Customer::id));
        return customers;
    }

    void create(String firstName, String lastName) throws IOException {
        var data = load();
        long id = Long.parseLong(data.getProperty("nextId"));
        put(data, new Customer(id, firstName, lastName));
        data.setProperty("nextId", Long.toString(id + 1));
        save(data);
    }

    boolean update(long id, String firstName, String lastName) throws IOException {
        var data = load();
        if (!data.containsKey(id + ".firstName")) {
            return false;
        }
        put(data, new Customer(id, firstName, lastName));
        save(data);
        return true;
    }

    boolean delete(long id) throws IOException {
        var data = load();
        if (data.remove(id + ".firstName") == null) {
            return false;
        }
        data.remove(id + ".lastName");
        save(data);
        return true;
    }

    private Properties load() throws IOException {
        var data = new Properties();
        try (var input = Files.newInputStream(file)) {
            data.load(input);
        }
        return data;
    }

    private static void put(Properties data, Customer customer) {
        data.setProperty(customer.id() + ".firstName", customer.firstName());
        data.setProperty(customer.id() + ".lastName", customer.lastName());
    }

    private void save(Properties data) throws IOException {
        Path pending = Files.createTempFile(file.getParent(), "customers-", ".tmp");
        try {
            try (var output = Files.newOutputStream(pending)) {
                data.store(output, "Customer directory");
            }
            Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(pending);
        }
    }
}

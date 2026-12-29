package ua.sumdu.traveler.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.stream.Stream;

import ua.sumdu.traveler.sharding.ShardMapping;
import ua.sumdu.traveler.sharding.ShardRegistry;

public class RebalanceTool {

    public static final String COMMAND = "rebalance";

    private final PrintStream out;
    private final PrintStream err;

    public RebalanceTool(PrintStream out, PrintStream err) {
        this.out = out;
        this.err = err;
    }

    public int run(String[] args) {
        Options o;
        try {
            o = Options.parse(args);
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            err.println("Usage: rebalance [--mapping FILE] [--migrations DIR] [--user NAME] [--timeout SECONDS] [--drop-source] db_N TARGET_SERVER");
            err.println("       password from DB_PASSWORD, registry from SHARD_REGISTRY_URLS");
            return 1;
        }

        ShardRegistry registry = new ShardRegistry(System.getenv("SHARD_REGISTRY_URLS"), o.mapping(), o.user(), o.password());
        ShardMapping mapping;
        try {
            mapping = registry.read();
        } catch (RuntimeException e) {
            err.println("Cannot read shard mapping: " + e.getMessage());
            return 1;
        }
        String key = o.key();
        String db = "db_" + key;
        String sourceUrl = mapping.url(key);
        String source = ShardMapping.host(sourceUrl);
        int sourcePort = ShardMapping.port(sourceUrl);
        String target = o.target();
        String targetUrl = "jdbc:postgresql://" + target + ":" + o.targetPort() + "/" + db;
        String slot = "move_" + db;
        out.printf("Moving %s from %s to %s (mapping from %s)%n", db, source, target, registry.lastSource());
        if (source.equals(target)) {
            err.println(db + " is already on " + target);
            return 1;
        }

        long lockedAt = 0;
        Connection lock = null;
        boolean switched = false;
        try (Connection sourceAdmin = connect(adminUrl(sourceUrl), o);
             Connection targetAdmin = connect(adminUrl(targetUrl), o)) {

            prepareTargetDatabase(targetAdmin, db, o);
            try (Connection sourceDb = connect(sourceUrl, o);
                 Connection targetDb = connect(targetUrl, o)) {
                applyMigrations(targetDb, o.migrations());
                checkSameSchema(sourceDb, targetDb);

                out.println("1. Logical replication " + source + "/" + db + " -> " + target + "/" + db);
                exec(sourceDb, "DROP PUBLICATION IF EXISTS " + slot);
                exec(sourceDb, "CREATE PUBLICATION " + slot + " FOR ALL TABLES");
                String conn = "host=" + source + " port=" + sourcePort + " dbname=" + db
                        + " user=" + o.user() + " password=" + o.password();
                exec(targetDb, "CREATE SUBSCRIPTION " + slot + " CONNECTION '" + conn.replace("'", "''")
                        + "' PUBLICATION " + slot + " WITH (copy_data = true)");

                out.println("2. Waiting for the initial copy");
                waitInitialSync(targetDb, o.timeoutSeconds());

                out.println("3. ACCESS EXCLUSIVE locks on " + db + " at " + source);
                lock = connect(sourceUrl, o);
                lock.setAutoCommit(false);
                List<String> tables = tables(lock);
                exec(lock, "SET LOCAL lock_timeout = '" + o.timeoutSeconds() + "s'");
                exec(lock, "LOCK TABLE " + String.join(", ", tables) + " IN ACCESS EXCLUSIVE MODE");
                lockedAt = System.nanoTime();
                Map<String, String> expected = checksums(lock, tables);
                waitSameData(targetDb, tables, expected, o.timeoutSeconds());
                expected.forEach((table, sum) -> out.printf("   %s: %s rows, md5 %s, identical on both servers%n",
                        table, sum.substring(0, sum.indexOf(':')), sum.substring(sum.indexOf(':') + 1)));

                out.println("4. Switching " + target + "/" + db + " from replica to master");
                copySequences(lock, targetDb);
                exec(targetDb, "ALTER SUBSCRIPTION " + slot + " DISABLE");
                exec(targetDb, "ALTER SUBSCRIPTION " + slot + " SET (slot_name = NONE)");
                exec(targetDb, "DROP SUBSCRIPTION " + slot);
                switched = true;

                out.println("5. Updating shard mapping: " + db + " -> " + targetUrl);
                if (registry.usesRegistry()) {
                    registry.update(key, target, targetUrl);
                    out.println("   registry updated");
                }
                if (Files.isWritable(o.mapping())) {
                    mapping.withUrl(key, targetUrl).save(o.mapping());
                    out.println("   " + o.mapping() + " updated");
                }

                out.println("6. Closing " + source + "/" + db + " for clients");
                exec(sourceAdmin, "ALTER DATABASE " + db + " WITH ALLOW_CONNECTIONS false");
                int terminated = terminateOthers(sourceAdmin, db, pid(lock));
                lock.rollback();
                lock.close();
                lock = null;
                out.printf("   tables were locked for %d ms, %d client session(s) terminated%n",
                        (System.nanoTime() - lockedAt) / 1_000_000, terminated);
            }
            dropSlot(sourceAdmin, slot);
            if (o.dropSource()) {
                exec(sourceAdmin, "DROP DATABASE " + db + " WITH (FORCE)");
                out.println("   " + source + "/" + db + " dropped");
            }
            out.println("7. Applications reload the mapping on the next query to " + db + " or within the refresh interval");
            out.println("Done: " + db + " is served by " + target);
            return 0;
        } catch (SQLException | RuntimeException e) {
            err.println("Rebalance failed: " + e.getMessage());
            if (lock != null) {
                try {
                    lock.rollback();
                    lock.close();
                } catch (SQLException ignored) {
                }
            }
            if (!switched) {
                cleanup(o, sourceUrl, targetUrl, db, slot);
                out.println(db + " stays on " + source + ", nothing was changed");
            } else {
                out.println(db + " was switched to " + target + " but the last steps failed, check the mapping");
            }
            return 1;
        }
    }

    private void prepareTargetDatabase(Connection targetAdmin, String db, Options o) throws SQLException {
        try (PreparedStatement st = targetAdmin.prepareStatement(
                "SELECT datallowconn FROM pg_database WHERE datname = ?")) {
            st.setString(1, db);
            try (ResultSet rs = st.executeQuery()) {
                if (rs.next()) {
                    if (rs.getBoolean(1)) {
                        throw new IllegalStateException(db + " already exists on the target server and accepts connections");
                    }
                    out.println("   dropping an old closed copy of " + db + " on the target server");
                    exec(targetAdmin, "DROP DATABASE " + db + " WITH (FORCE)");
                }
            }
        }
        exec(targetAdmin, "CREATE DATABASE " + db);
        out.println("   created " + db + " on the target server");
    }

    private void applyMigrations(Connection targetDb, Path dir) throws SQLException {
        List<Path> files;
        try (Stream<Path> list = Files.list(dir)) {
            files = list.filter(p -> p.toString().endsWith(".sql")).sorted().toList();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read migrations from " + dir + ": " + e.getMessage());
        }
        for (Path file : files) {
            try {
                exec(targetDb, Files.readString(file));
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read " + file + ": " + e.getMessage());
            }
        }
        out.println("   schema created from " + files.size() + " migration(s) in " + dir);
    }

    private void checkSameSchema(Connection sourceDb, Connection targetDb) throws SQLException {
        String sql = "SELECT table_name || '.' || column_name || ':' || data_type FROM information_schema.columns "
                + "WHERE table_schema = 'public' ORDER BY 1";
        List<String> a = list(sourceDb, sql);
        List<String> b = list(targetDb, sql);
        if (!a.equals(b)) {
            List<String> diff = new ArrayList<>(a);
            diff.removeAll(b);
            throw new IllegalStateException("Schema of the new database differs from the source, missing: " + diff);
        }
    }

    private void waitInitialSync(Connection targetDb, int timeoutSeconds) throws SQLException {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (true) {
            try (Statement st = targetDb.createStatement();
                 ResultSet rs = st.executeQuery("SELECT count(*), count(*) FILTER (WHERE srsubstate = 'r') FROM pg_subscription_rel")) {
                rs.next();
                int total = rs.getInt(1);
                int ready = rs.getInt(2);
                if (total > 0 && total == ready) {
                    out.println("   " + ready + " table(s) copied and streaming");
                    return;
                }
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("Initial copy did not finish in " + timeoutSeconds + " s");
            }
            sleep(200);
        }
    }

    private List<String> tables(Connection c) throws SQLException {
        List<String> tables = list(c, "SELECT quote_ident(tablename) FROM pg_tables WHERE schemaname = 'public' ORDER BY 1");
        if (tables.isEmpty()) {
            throw new IllegalStateException("No tables to move");
        }
        return tables;
    }

    private Map<String, String> checksums(Connection c, List<String> tables) throws SQLException {
        Map<String, String> sums = new LinkedHashMap<>();
        for (String table : tables) {
            sums.put(table, checksum(c, table));
        }
        return sums;
    }

    private static String checksum(Connection c, String table) throws SQLException {
        String sql = "SELECT count(*) || ':' || coalesce(md5(string_agg(t::text, '|' ORDER BY t::text)), '') FROM " + table + " t";
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            rs.next();
            return rs.getString(1);
        }
    }

    private void waitSameData(Connection targetDb, List<String> tables, Map<String, String> expected, int timeoutSeconds)
            throws SQLException {
        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (true) {
            if (checksums(targetDb, tables).equals(expected)) {
                return;
            }
            if (System.currentTimeMillis() > deadline) {
                throw new IllegalStateException("Replica did not catch up in " + timeoutSeconds + " s");
            }
            sleep(100);
        }
    }

    private void copySequences(Connection sourceDb, Connection targetDb) throws SQLException {
        List<String> seqs = list(sourceDb, "SELECT format('SELECT setval(%L, %s, %s)', quote_ident(schemaname) || '.' || quote_ident(sequencename), "
                + "coalesce(last_value, start_value), (last_value IS NOT NULL)::text) FROM pg_sequences WHERE schemaname = 'public'");
        for (String setval : seqs) {
            exec(targetDb, setval);
        }
    }

    private void dropSlot(Connection admin, String slot) throws SQLException {
        long deadline = System.currentTimeMillis() + 15_000;
        while (true) {
            List<String> state = list(admin, "SELECT active::text FROM pg_replication_slots WHERE slot_name = '" + slot + "'");
            if (state.isEmpty()) {
                return;
            }
            if ("false".equals(state.get(0))) {
                exec(admin, "SELECT pg_drop_replication_slot('" + slot + "')");
                return;
            }
            if (System.currentTimeMillis() > deadline) {
                out.println("   replication slot " + slot + " is still active, drop it later with pg_drop_replication_slot");
                return;
            }
            sleep(200);
        }
    }

    private static int terminateOthers(Connection admin, String db, int keepPid) throws SQLException {
        try (PreparedStatement st = admin.prepareStatement(
                "SELECT count(*) FILTER (WHERE pg_terminate_backend(pid)) FROM pg_stat_activity WHERE datname = ? AND pid <> ? AND pid <> pg_backend_pid()")) {
            st.setString(1, db);
            st.setInt(2, keepPid);
            try (ResultSet rs = st.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    private static int pid(Connection c) throws SQLException {
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT pg_backend_pid()")) {
            rs.next();
            return rs.getInt(1);
        }
    }

    private void cleanup(Options o, String sourceUrl, String targetUrl, String db, String slot) {
        try (Connection targetAdmin = connect(adminUrl(targetUrl), o)) {
            try (Connection targetDb = connect(targetUrl, o)) {
                exec(targetDb, "ALTER SUBSCRIPTION " + slot + " DISABLE");
                exec(targetDb, "ALTER SUBSCRIPTION " + slot + " SET (slot_name = NONE)");
                exec(targetDb, "DROP SUBSCRIPTION " + slot);
            } catch (SQLException ignored) {
            }
            exec(targetAdmin, "DROP DATABASE IF EXISTS " + db + " WITH (FORCE)");
        } catch (SQLException ignored) {
        }
        try (Connection sourceAdmin = connect(adminUrl(sourceUrl), o)) {
            exec(sourceAdmin, "SELECT pg_drop_replication_slot(slot_name) FROM pg_replication_slots WHERE slot_name = '" + slot + "'");
            try (Connection sourceDb = connect(sourceUrl, o)) {
                exec(sourceDb, "DROP PUBLICATION IF EXISTS " + slot);
            }
        } catch (SQLException ignored) {
        }
    }

    private static String adminUrl(String url) {
        return url.substring(0, url.lastIndexOf('/') + 1) + "postgres";
    }

    private static Connection connect(String url, Options o) throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", o.user());
        props.setProperty("password", o.password());
        props.setProperty("connectTimeout", "5");
        return DriverManager.getConnection(url, props);
    }

    private static void exec(Connection c, String sql) throws SQLException {
        try (Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    private static List<String> list(Connection c, String sql) throws SQLException {
        List<String> rows = new ArrayList<>();
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                rows.add(rs.getString(1));
            }
        }
        return rows;
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted");
        }
    }

    record Options(Path mapping, Path migrations, String user, String password, int timeoutSeconds,
                   boolean dropSource, String key, String target, int targetPort) {

        static Options parse(String[] args) {
            String mapping = envOr("SHARD_MAPPING", "mapping.local.json");
            String migrations = "db/migrations";
            String user = envOr("DB_USER", "traveler");
            int timeout = 60;
            boolean drop = false;
            List<String> positional = new ArrayList<>();
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--mapping" -> mapping = value(args, ++i, "--mapping");
                    case "--migrations" -> migrations = value(args, ++i, "--migrations");
                    case "--user" -> user = value(args, ++i, "--user");
                    case "--timeout" -> timeout = Integer.parseInt(value(args, ++i, "--timeout"));
                    case "--drop-source" -> drop = true;
                    default -> {
                        if (args[i].startsWith("--")) {
                            throw new IllegalArgumentException("Unknown option " + args[i]);
                        }
                        positional.add(args[i]);
                    }
                }
            }
            if (positional.size() != 2) {
                throw new IllegalArgumentException("Shard database and target server are required");
            }
            String password = System.getenv("DB_PASSWORD");
            if (password == null || password.isEmpty()) {
                throw new IllegalArgumentException("Set the DB_PASSWORD environment variable");
            }
            String key = ShardMapping.keyOf(positional.get(0));
            String target = positional.get(1);
            int port = 5432;
            int colon = target.lastIndexOf(':');
            if (colon > 0) {
                port = Integer.parseInt(target.substring(colon + 1));
                target = target.substring(0, colon);
            }
            if (!target.matches("[A-Za-z0-9_.-]+")) {
                throw new IllegalArgumentException("Invalid target server " + target);
            }
            return new Options(Path.of(mapping), Path.of(migrations), user, password, timeout, drop, key, target, port);
        }

        private static String value(String[] args, int i, String option) {
            if (i >= args.length) {
                throw new IllegalArgumentException(option + " needs a value");
            }
            return args[i];
        }

        private static String envOr(String name, String fallback) {
            String v = System.getenv(name);
            return v == null || v.isBlank() ? fallback : v;
        }
    }
}

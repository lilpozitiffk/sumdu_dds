package ua.sumdu.traveler.cli;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import ua.sumdu.traveler.sharding.ShardMapping;
import ua.sumdu.traveler.sharding.ShardRegistry;

public class ApplySqlTool {

    public static final String COMMAND = "apply-sql";

    private final PrintStream out;
    private final PrintStream err;

    public ApplySqlTool(PrintStream out, PrintStream err) {
        this.out = out;
        this.err = err;
    }

    public int run(String[] args) {
        Options options;
        try {
            options = Options.parse(args);
        } catch (IllegalArgumentException e) {
            err.println(e.getMessage());
            err.println("Usage: apply-sql [--mapping FILE] [--user NAME] SCRIPT.sql   (password from DB_PASSWORD)");
            return 1;
        }

        ShardMapping mapping;
        String sql;
        try {
            ShardRegistry registry = new ShardRegistry(System.getenv("SHARD_REGISTRY_URLS"), options.mapping(),
                    options.user(), options.password());
            mapping = registry.read();
            out.println("Shard mapping from " + registry.lastSource());
            sql = Files.readString(options.script());
        } catch (RuntimeException | IOException e) {
            err.println("Cannot start: " + e.getMessage());
            return 1;
        }
        if (sql.isBlank()) {
            err.println("Script " + options.script() + " is empty");
            return 1;
        }

        String txPrefix = "apply_sql_" + System.currentTimeMillis() + "_";
        Map<String, Connection> connections = new LinkedHashMap<>();
        try {
            out.println("Applying " + options.script() + " to " + mapping.urls().size() + " databases");

            for (Map.Entry<String, String> e : mapping.urls().entrySet()) {
                Connection c = DriverManager.getConnection(e.getValue(), options.user(), options.password());
                c.setAutoCommit(false);
                connections.put(e.getKey(), c);
            }

            List<String> failed = new ArrayList<>();
            for (Map.Entry<String, Connection> e : connections.entrySet()) {
                long t0 = System.nanoTime();
                try (Statement st = e.getValue().createStatement()) {
                    st.execute(sql);
                    out.printf("  db_%s  executed (%d ms)%n", e.getKey(), (System.nanoTime() - t0) / 1_000_000);
                } catch (SQLException ex) {
                    failed.add(e.getKey());
                    out.printf("  db_%s  FAILED: %s%n", e.getKey(), ex.getMessage());
                }
            }
            if (!failed.isEmpty()) {
                rollbackAll(connections);
                out.println("Script failed in " + failed.size() + " database(s), rolled back everywhere. Nothing was changed");
                return 1;
            }

            List<String> prepared = new ArrayList<>();
            for (Map.Entry<String, Connection> e : connections.entrySet()) {
                try (Statement st = e.getValue().createStatement()) {
                    st.execute("PREPARE TRANSACTION '" + txPrefix + e.getKey() + "'");
                    prepared.add(e.getKey());
                } catch (SQLException ex) {
                    out.printf("  db_%s  PREPARE FAILED: %s%n", e.getKey(), ex.getMessage());
                    abortPrepared(connections, prepared, txPrefix);
                    out.println("Prepare failed, rolled back everywhere. Nothing was changed");
                    return 1;
                }
            }
            out.println("Prepared in all databases, committing");

            List<String> notCommitted = new ArrayList<>();
            for (Map.Entry<String, Connection> e : connections.entrySet()) {
                Connection c = e.getValue();
                try (Statement st = c.createStatement()) {
                    c.setAutoCommit(true);
                    st.execute("COMMIT PREPARED '" + txPrefix + e.getKey() + "'");
                } catch (SQLException ex) {
                    notCommitted.add(e.getKey());
                    out.printf("  db_%s  COMMIT PREPARED FAILED: %s%n", e.getKey(), ex.getMessage());
                }
            }
            if (!notCommitted.isEmpty()) {
                out.println("Committed partially. These prepared transactions are still waiting on their servers;");
                out.println("run COMMIT PREPARED for each of them when the server is available:");
                for (String key : notCommitted) {
                    out.println("  db_" + key + ": COMMIT PREPARED '" + txPrefix + key + "'");
                }
                return 2;
            }
            out.println("Committed in all " + connections.size() + " databases");
            return 0;
        } catch (SQLException e) {
            err.println("Cannot connect: " + e.getMessage());
            rollbackAll(connections);
            out.println("Nothing was changed");
            return 1;
        } finally {
            connections.values().forEach(ApplySqlTool::closeQuietly);
        }
    }

    private void rollbackAll(Map<String, Connection> connections) {
        for (Connection c : connections.values()) {
            try {
                c.rollback();
            } catch (SQLException ignored) {
            }
        }
    }

    private void abortPrepared(Map<String, Connection> connections, List<String> prepared, String txPrefix) {
        for (Map.Entry<String, Connection> e : connections.entrySet()) {
            Connection c = e.getValue();
            try {
                if (prepared.contains(e.getKey())) {
                    c.setAutoCommit(true);
                    try (Statement st = c.createStatement()) {
                        st.execute("ROLLBACK PREPARED '" + txPrefix + e.getKey() + "'");
                    }
                } else {
                    c.rollback();
                }
            } catch (SQLException ex) {
                out.printf("  db_%s  ROLLBACK FAILED: %s%n", e.getKey(), ex.getMessage());
            }
        }
    }

    private static void closeQuietly(Connection c) {
        try {
            c.close();
        } catch (SQLException ignored) {
        }
    }

    record Options(Path mapping, String user, String password, Path script) {

        static Options parse(String[] args) {
            String mapping = envOr("SHARD_MAPPING", "mapping.local.json");
            String user = envOr("DB_USER", "traveler");
            String script = null;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--mapping" -> mapping = value(args, ++i, "--mapping");
                    case "--user" -> user = value(args, ++i, "--user");
                    default -> {
                        if (args[i].startsWith("--")) {
                            throw new IllegalArgumentException("Unknown option " + args[i]);
                        }
                        if (script != null) {
                            throw new IllegalArgumentException("Only one script file is allowed");
                        }
                        script = args[i];
                    }
                }
            }
            if (script == null) {
                throw new IllegalArgumentException("Script file is required");
            }
            String password = System.getenv("DB_PASSWORD");
            if (password == null || password.isEmpty()) {
                throw new IllegalArgumentException("Set the DB_PASSWORD environment variable");
            }
            return new Options(Path.of(mapping), user, password, Path.of(script));
        }

        private static String value(String[] args, int i, String option) {
            if (i >= args.length) {
                throw new IllegalArgumentException(option + " needs a value");
            }
            return args[i];
        }

        private static String envOr(String name, String fallback) {
            String v = System.getenv(name);
            return v == null || v.isEmpty() ? fallback : v;
        }
    }
}

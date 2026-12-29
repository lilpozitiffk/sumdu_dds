package ua.sumdu.traveler.cli;

import java.io.PrintStream;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.support.TransactionTemplate;

import ua.sumdu.traveler.domain.TravelPlanAggregate;
import ua.sumdu.traveler.eventstore.EventSerializer;
import ua.sumdu.traveler.eventstore.EventStore;
import ua.sumdu.traveler.projection.PlanProjector;
import ua.sumdu.traveler.service.PlanCommands;
import ua.sumdu.traveler.sharding.ShardMapping;
import ua.sumdu.traveler.sharding.ShardRegistry;

public class RebuildProjectionsTool {

    public static final String COMMAND = "rebuild-projections";

    private final PrintStream out;
    private final PrintStream err;

    public RebuildProjectionsTool(PrintStream out, PrintStream err) {
        this.out = out;
        this.err = err;
    }

    public int run(String[] args) {
        Options options;
        ShardMapping mapping;
        try {
            options = Options.parse(args);
            ShardRegistry registry = new ShardRegistry(System.getenv("SHARD_REGISTRY_URLS"), options.mapping(),
                    options.user(), options.password());
            mapping = registry.read();
            out.println("Shard mapping from " + registry.lastSource());
        } catch (RuntimeException e) {
            err.println(e.getMessage());
            err.println("Usage: rebuild-projections [--check] [--mapping FILE] [--user NAME]   (password from DB_PASSWORD)");
            return 1;
        }
        EventSerializer serializer = new EventSerializer();
        int totalStreams = 0;
        int totalRows = 0;
        for (Map.Entry<String, String> shard : mapping.urls().entrySet()) {
            String db = "db_" + shard.getKey();
            SingleConnectionDataSource ds = new SingleConnectionDataSource(shard.getValue(), options.user(), options.password(), true);
            try {
                JdbcClient jdbc = JdbcClient.create(ds);
                EventStore store = new EventStore(jdbc, serializer);
                PlanProjector projector = new PlanProjector(jdbc);
                TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
                int[] result = tx.execute(status -> {
                    int streams = 0;
                    int rows = 0;
                    for (UUID id : store.streamIds()) {
                        TravelPlanAggregate plan = PlanCommands.replay(id, store.load(id));
                        rows += projector.rebuild(plan);
                        streams++;
                    }
                    for (UUID orphan : projector.plansWithoutStream()) {
                        rows += projector.deletePlan(orphan);
                    }
                    if (options.check()) {
                        status.setRollbackOnly();
                    }
                    return new int[] {streams, rows};
                });
                out.printf("  %-5s %5d streams, %4d rows %s%n", db, result[0], result[1],
                        options.check() ? "differ" : "changed");
                totalStreams += result[0];
                totalRows += result[1];
            } catch (RuntimeException e) {
                err.printf("  %-5s FAILED: %s%n", db, e.getMessage());
                return 1;
            } finally {
                ds.destroy();
            }
        }
        if (options.check()) {
            out.printf("Checked %d streams, %d projection rows differ from the event log%n", totalStreams, totalRows);
            return totalRows == 0 ? 0 : 3;
        }
        out.printf("Rebuilt %d streams, %d projection rows changed%n", totalStreams, totalRows);
        return 0;
    }

    record Options(Path mapping, String user, String password, boolean check) {

        static Options parse(String[] args) {
            String mapping = envOr("SHARD_MAPPING", "mapping.local.json");
            String user = envOr("DB_USER", "traveler");
            boolean check = false;
            for (int i = 0; i < args.length; i++) {
                switch (args[i]) {
                    case "--mapping" -> mapping = value(args, ++i, "--mapping");
                    case "--user" -> user = value(args, ++i, "--user");
                    case "--check" -> check = true;
                    default -> throw new IllegalArgumentException("Unknown option " + args[i]);
                }
            }
            String password = System.getenv("DB_PASSWORD");
            if (password == null || password.isEmpty()) {
                throw new IllegalArgumentException("Set the DB_PASSWORD environment variable");
            }
            return new Options(Path.of(mapping), user, password, check);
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

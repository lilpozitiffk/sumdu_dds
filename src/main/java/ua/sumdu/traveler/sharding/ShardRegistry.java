package ua.sumdu.traveler.sharding;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public class ShardRegistry {

    private final List<String> registryUrls;
    private final Path mappingFile;
    private final String user;
    private final String password;
    private volatile String lastSource = "none";

    public ShardRegistry(String registryUrls, Path mappingFile, String user, String password) {
        this.registryUrls = registryUrls == null ? List.of() : Arrays.stream(registryUrls.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        this.mappingFile = mappingFile;
        this.user = user;
        this.password = password;
    }

    public static ShardRegistry fromEnvironment(String mappingFileFallback, String user, String password) {
        String file = System.getenv("SHARD_MAPPING");
        return new ShardRegistry(System.getenv("SHARD_REGISTRY_URLS"),
                Path.of(file == null || file.isBlank() ? mappingFileFallback : file), user, password);
    }

    public boolean usesRegistry() {
        return !registryUrls.isEmpty();
    }

    public List<String> registryUrls() {
        return registryUrls;
    }

    public Path mappingFile() {
        return mappingFile;
    }

    public String lastSource() {
        return lastSource;
    }

    public ShardMapping read() {
        SQLException last = null;
        for (String url : registryUrls) {
            try (Connection c = connect(url)) {
                ShardMapping mapping = read(c, url);
                lastSource = "registry " + ShardMapping.host(url);
                return mapping;
            } catch (SQLException e) {
                last = e;
            } catch (IllegalStateException e) {
                last = new SQLException(e.getMessage(), e);
            }
        }
        if (Files.isReadable(mappingFile)) {
            ShardMapping mapping = ShardMapping.load(mappingFile);
            lastSource = "file " + mappingFile;
            return mapping;
        }
        throw new IllegalStateException("Shard registry is not available"
                + (last == null ? "" : ": " + last.getMessage()) + " and mapping file " + mappingFile + " is missing");
    }

    public void update(String key, String server, String url) throws SQLException {
        if (registryUrls.isEmpty()) {
            throw new SQLException("SHARD_REGISTRY_URLS is not set");
        }
        try (Connection c = connect(registryUrls.get(0));
             PreparedStatement st = c.prepareStatement(
                     "UPDATE shard_map SET server = ?, url = ?, updated_at = now() WHERE shard_key = ?")) {
            st.setString(1, server);
            st.setString(2, url);
            st.setString(3, key);
            if (st.executeUpdate() != 1) {
                throw new SQLException("Registry has no row for shard " + key);
            }
        }
    }

    private Connection connect(String url) throws SQLException {
        Properties props = new Properties();
        props.setProperty("user", user);
        props.setProperty("password", password);
        props.setProperty("connectTimeout", "3");
        props.setProperty("socketTimeout", "5");
        return DriverManager.getConnection(url, props);
    }

    private static ShardMapping read(Connection c, String url) throws SQLException {
        Map<String, String> urls = new LinkedHashMap<>();
        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery("SELECT shard_key, url FROM shard_map ORDER BY shard_key")) {
            while (rs.next()) {
                urls.put(rs.getString(1).trim(), rs.getString(2));
            }
        }
        return ShardMapping.of(urls, url);
    }
}

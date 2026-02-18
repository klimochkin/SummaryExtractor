package demo.summaryextractor.common;

import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

import javax.sql.DataSource;
import java.sql.*;

@Configuration
public class DataSourceConfig {

    private static final Logger log = LoggerFactory.getLogger(DataSourceConfig.class);

    @Value("${spring.datasource.url}")
    private String url;

    @Value("${spring.datasource.username}")
    private String username;

    @Value("${spring.datasource.password}")
    private String password;

    @Bean
    @Primary
    public DataSource dataSource() {
        ensureDatabaseExists(url, username, password);
        HikariDataSource ds = new HikariDataSource();
        ds.setJdbcUrl(url);
        ds.setUsername(username);
        ds.setPassword(password);
        return ds;
    }

    private void ensureDatabaseExists(String url, String username, String password) {
        int lastSlash = url.lastIndexOf('/');
        String dbNameRaw = url.substring(lastSlash + 1);
        String dbName = dbNameRaw.contains("?") ? dbNameRaw.substring(0, dbNameRaw.indexOf('?')) : dbNameRaw;
        String adminUrl = url.substring(0, lastSlash) + "/postgres";

        try (Connection conn = DriverManager.getConnection(adminUrl, username, password);
             PreparedStatement ps = conn.prepareStatement("SELECT 1 FROM pg_database WHERE datname = ?")) {
            ps.setString(1, dbName);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) {
                log.info("Database '{}' not found, creating...", dbName);
                try (Statement stmt = conn.createStatement()) {
                    stmt.execute("CREATE DATABASE \"" + dbName + "\"");
                }
                log.info("Database '{}' created successfully", dbName);
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Failed to ensure database '" + dbName + "' exists: " + e.getMessage(), e);
        }
    }
}
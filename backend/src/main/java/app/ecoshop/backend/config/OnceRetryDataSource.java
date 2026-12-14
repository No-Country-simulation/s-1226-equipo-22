package app.ecoshop.backend.config;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Retries a failed connection once so Neon can wake from sleep (ARCHITECTURE §18.4).
 */
public final class OnceRetryDataSource extends DelegatingDataSource {

    public OnceRetryDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        try {
            return super.getConnection();
        } catch (SQLException first) {
            return super.getConnection();
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        try {
            return super.getConnection(username, password);
        } catch (SQLException first) {
            return super.getConnection(username, password);
        }
    }
}

package app.ecoshop.backend.config;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLTransientException;
import javax.sql.DataSource;
import org.springframework.jdbc.datasource.DelegatingDataSource;

/**
 * Retries a transient connection failure once so Neon can wake from sleep (ARCHITECTURE §18.4).
 */
public final class OnceRetryDataSource extends DelegatingDataSource implements AutoCloseable {

    public OnceRetryDataSource(DataSource target) {
        super(target);
    }

    @Override
    public Connection getConnection() throws SQLException {
        try {
            return super.getConnection();
        } catch (SQLException first) {
            if (!isTransientConnectionFailure(first)) {
                throw first;
            }
            return super.getConnection();
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        try {
            return super.getConnection(username, password);
        } catch (SQLException first) {
            if (!isTransientConnectionFailure(first)) {
                throw first;
            }
            return super.getConnection(username, password);
        }
    }

    @Override
    public void close() throws Exception {
        if (getTargetDataSource() instanceof AutoCloseable closeable) {
            closeable.close();
        }
    }

    private static boolean isTransientConnectionFailure(SQLException ex) {
        if (ex instanceof SQLTransientException) {
            return true;
        }
        String sqlState = ex.getSQLState();
        return sqlState != null && (sqlState.startsWith("08") || sqlState.startsWith("57P"));
    }
}

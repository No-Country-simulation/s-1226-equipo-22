package app.ecoshop.backend.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.Connection;
import java.sql.SQLException;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;

class OnceRetryDataSourceTest {

    interface CloseableDataSource extends DataSource, AutoCloseable {}

    @Test
    void retriesOnceOnTransientConnectionFailure() throws Exception {
        CloseableDataSource target = mock(CloseableDataSource.class);
        Connection connection = mock(Connection.class);
        when(target.getConnection())
                .thenThrow(new SQLException("waking up", "08001"))
                .thenReturn(connection);

        try (OnceRetryDataSource dataSource = new OnceRetryDataSource(target)) {
            assertThat(dataSource.getConnection()).isSameAs(connection);
        }

        verify(target, times(2)).getConnection();
        verify(target, times(1)).close();
    }

    @Test
    void doesNotRetryOnAuthenticationFailure() throws Exception {
        CloseableDataSource target = mock(CloseableDataSource.class);
        when(target.getConnection()).thenThrow(new SQLException("bad password", "28P01"));

        try (OnceRetryDataSource dataSource = new OnceRetryDataSource(target)) {
            assertThatThrownBy(dataSource::getConnection)
                    .isInstanceOf(SQLException.class)
                    .hasMessage("bad password");
        }

        verify(target, times(1)).getConnection();
        verify(target, times(1)).close();
    }
}

package app.ecoshop.backend.config;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

@Configuration
public class DataSourceConfig {

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    static BeanPostProcessor onceRetryDataSourcePostProcessor() {
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof HikariDataSource hikari && !(bean instanceof OnceRetryDataSource)) {
                    return new OnceRetryDataSource(hikari);
                }
                return bean;
            }
        };
    }
}

package ufrn.bcc.service_alpha.Configuration;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.flyway.autoconfigure.FlywayDataSource;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy;

@Configuration
@EnableConfigurationProperties(DataSourceProperties.class)
public class BancoConfig {

    @Bean
    @FlywayDataSource
    HikariDataSource liderDataSource(DataSourceProperties properties) {
        return properties.initializeDataSourceBuilder()
                .type(HikariDataSource.class)
                .build();
    }

    @Bean
    @ConfigurationProperties("app.datasource.follower")
    HikariDataSource followerDataSource() {
        var follower = new HikariDataSource();
        follower.setReadOnly(true);
        return follower;
    }

    @Bean
    @Primary
    DataSource dataSource(
            @Qualifier("liderDataSource") DataSource lider,
            @Qualifier("followerDataSource") DataSource follower) {

        var roteador = new LazyConnectionDataSourceProxy(lider);
        roteador.setReadOnlyDataSource(follower);
        return roteador;
    }
}
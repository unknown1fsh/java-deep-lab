package com.javadeeplab.shared.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.boot.SpringApplication;
import org.springframework.mock.env.MockEnvironment;

class DatabaseUrlEnvironmentPostProcessorTest {

    private final DatabaseUrlEnvironmentPostProcessor processor = new DatabaseUrlEnvironmentPostProcessor();

    @Test
    void herokuStyleUrlBecomesJdbcPropertiesWithTls() {
        Map<String, Object> properties = DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties(
                "postgres://lab_user:s3cr%40t@ec2-1-2-3-4.compute-1.amazonaws.com:5432/d8abc");

        assertThat(properties)
                .containsEntry(
                        "spring.datasource.url",
                        "jdbc:postgresql://ec2-1-2-3-4.compute-1.amazonaws.com:5432/d8abc?sslmode=require")
                .containsEntry("spring.datasource.username", "lab_user")
                .containsEntry("spring.datasource.password", "s3cr@t");
    }

    @Test
    void explicitSslModeAndDefaultPortAreKept() {
        Map<String, Object> properties = DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties(
                "postgresql://lab:lab@localhost/javadeeplab?sslmode=disable");

        assertThat(properties)
                .containsEntry("spring.datasource.url", "jdbc:postgresql://localhost:5432/javadeeplab?sslmode=disable");
    }

    @Test
    void otherQueryParametersFollowTheAddedSslMode() {
        Map<String, Object> properties = DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties(
                "postgres://lab:lab@db:6543/lab?connectTimeout=5");

        assertThat(properties)
                .containsEntry(
                        "spring.datasource.url", "jdbc:postgresql://db:6543/lab?sslmode=require&connectTimeout=5");
    }

    @Test
    void appliesDatabaseUrlAheadOfTheDefaults() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/javadeeplab")
                .withProperty("DATABASE_URL", "postgres://u:p@db.example:5432/demo");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getProperty("spring.datasource.url"))
                .isEqualTo("jdbc:postgresql://db.example:5432/demo?sslmode=require");
        assertThat(environment.getProperty("spring.datasource.password")).isEqualTo("p");
    }

    @Test
    void explicitSpringDatasourceUrlWins() {
        MockEnvironment environment = new MockEnvironment()
                .withProperty("SPRING_DATASOURCE_URL", "jdbc:postgresql://override:5432/x")
                .withProperty("DATABASE_URL", "postgres://u:p@db.example:5432/demo");

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getPropertySources().contains(DatabaseUrlEnvironmentPostProcessor.PROPERTY_SOURCE_NAME))
                .isFalse();
    }

    @Test
    void withoutDatabaseUrlNothingChanges() {
        MockEnvironment environment = new MockEnvironment();

        processor.postProcessEnvironment(environment, new SpringApplication());

        assertThat(environment.getPropertySources().contains(DatabaseUrlEnvironmentPostProcessor.PROPERTY_SOURCE_NAME))
                .isFalse();
    }

    @Test
    void malformedUrlFailsWithoutEchoingTheSecret() {
        assertThatThrownBy(() ->
                        DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties("mysql://user:topsecret@db:3306/x"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageNotContaining("topsecret");
        assertThatThrownBy(() -> DatabaseUrlEnvironmentPostProcessor.toDataSourceProperties("postgres://db:5432/"))
                .isInstanceOf(IllegalStateException.class);
    }
}

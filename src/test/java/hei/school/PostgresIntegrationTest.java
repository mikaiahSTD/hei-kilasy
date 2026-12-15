package hei.school;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Base class of the integration tests.
 *
 * <p>The tests run against a real PostgreSQL started by Testcontainers, with the production schema
 * and the production demo data, because the application speaks SQL (joins, casts, {@code ON CONFLICT})
 * that an in-memory database cannot reproduce faithfully.
 *
 * <p>The container is started once for the whole test run (not once per test class) and the mail
 * sender is replaced by a Mockito mock: no test sends an email and no mail server is needed.
 */
@SpringBootTest
abstract class PostgresIntegrationTest {

    private static final PostgreSQLContainer POSTGRES = startPostgres();

    @DynamicPropertySource
    static void datasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @MockitoBean
    JavaMailSender mailSender;

    private static PostgreSQLContainer startPostgres() {
        PostgreSQLContainer container = new PostgreSQLContainer("postgres:17");
        container.start();
        Runtime.getRuntime().addShutdownHook(new Thread(container::stop));
        return container;
    }
}

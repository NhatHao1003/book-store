package com.bookstore.admin;

import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.test.context.SpringBootTest;

// Run the same placement/edit/cancellation races against the dedicated database engine.
@EnabledIfEnvironmentVariable(named="TEST_DB_URL",matches="jdbc:mariadb://[^/]+/ecobook_test(?:\\?.*)?")
@SpringBootTest(properties={"spring.config.import=","spring.datasource.url=${TEST_DB_URL}",
        "spring.datasource.driver-class-name=${TEST_DB_DRIVER:org.mariadb.jdbc.Driver}",
        "spring.datasource.username=${TEST_DB_USER}","spring.datasource.password=${TEST_DB_PASSWORD:}",
        "spring.jpa.hibernate.ddl-auto=create-drop","app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=","ADMIN_PASSWORD=","app.search.semantic.enabled=false","app.ai.chat.enabled=false",
        "app.payments.sepay.enabled=false","app.payments.sepay.virtual-account="})
class MariaDbPromotionIntegrityTest extends AdminOrderApiTest {}

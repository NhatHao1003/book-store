package com.bookstore;

import com.bookstore.dto.ApiDtos.LoginRequest;
import com.bookstore.dto.ApiDtos.RegisterRequest;
import com.bookstore.entity.Account;
import com.bookstore.entity.Book;
import com.bookstore.entity.Category;
import com.bookstore.repository.AccountRepository;
import com.bookstore.repository.BookRepository;
import com.bookstore.repository.CategoryRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.config.import=",
        "spring.datasource.url=jdbc:h2:mem:ecobook_session_test;MODE=MySQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.jwt-secret=test-secret-with-more-than-thirty-two-bytes",
        "ADMIN_EMAIL=", "ADMIN_PASSWORD=", "app.search.semantic.enabled=false"})
@ContextConfiguration(initializers = CommerceApiTest.TestDatabaseGuard.class)
class CartSessionHttpTest {
    @LocalServerPort
    int port;

    @Autowired
    ObjectMapper json;

    @Autowired
    BookRepository books;

    @Autowired
    CategoryRepository categories;

    @Autowired
    AccountRepository accounts;

    @Autowired
    PasswordEncoder passwords;

    @ParameterizedTest
    @ValueSource(strings = {"login", "register"})
    void guestCartSurvivesAuthenticationUsingRealSessionCookies(String action) throws Exception {
        var book = seedBook();
        String email = UUID.randomUUID() + "@example.test";
        String password = "TestPass123";
        if (action.equals("login")) {
            var account = new Account();
            account.fullName = "Session Test";
            account.email = email;
            account.phone = "0912345678";
            account.passwordHash = passwords.encode(password);
            account.role = "CUSTOMER";
            account.status = "ACTIVE";
            accounts.save(account);
        }

        var cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
        var client = HttpClient.newBuilder()
                .cookieHandler(cookies)
                .connectTimeout(Duration.ofSeconds(10))
                .build();

        var initial = send(client, "GET", "/api/cart", null, null);
        assertEquals(200, initial.statusCode());
        assertEquals(0, json.readTree(initial.body()).get("count").asInt());
        String guestSession = sessionId(cookies);

        var added = send(client, "POST", "/api/cart/items",
                Map.of("bookId", book.id, "quantity", 2), null);
        assertEquals(200, added.statusCode());
        assertEquals(2, json.readTree(added.body()).get("count").asInt());

        Object credentials = action.equals("login")
                ? new LoginRequest(email, password)
                : new RegisterRequest("Session Test", email, "0912345678", password, password);
        var authenticated = send(client, "POST", "/api/auth/" + action, credentials, null);
        assertEquals(action.equals("login") ? 200 : 201, authenticated.statusCode());
        assertFalse(guestSession.equals(sessionId(cookies)), "Authentication must rotate the session ID");
        String token = json.readTree(authenticated.body()).get("token").asText();

        var profile = send(client, "GET", "/api/auth/me", null, token);
        assertEquals(200, profile.statusCode());
        assertEquals("CUSTOMER", json.readTree(profile.body()).get("role").asText());

        var restored = send(client, "GET", "/api/cart", null, token);
        assertEquals(200, restored.statusCode());
        JsonNode cart = json.readTree(restored.body());
        assertEquals(2, cart.get("count").asInt());
        assertEquals(book.id.intValue(), cart.get("items").get(0).get("book").get("id").asInt());
        assertEquals(2, cart.get("items").get(0).get("quantity").asInt());
        assertEquals(300000, cart.get("subtotal").asInt());

        // Model a guest read that reaches Tomcat only after the login rotation.
        // Its Set-Cookie would replace the browser's valid cart cookie if the
        // frontend allowed that obsolete request to finish.
        var staleRequest = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/cart"))
                .timeout(Duration.ofSeconds(10))
                .header("Cookie", "JSESSIONID=" + guestSession)
                .GET().build();
        var staleResponse = HttpClient.newHttpClient().send(staleRequest, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, staleResponse.statusCode());
        assertEquals(0, json.readTree(staleResponse.body()).get("count").asInt());
        assertTrue(staleResponse.headers().firstValue("Set-Cookie").isPresent(),
                "An obsolete guest session ID can produce a new empty session cookie");
    }

    private Book seedBook() {
        var category = new Category();
        category.name = "Session Test " + UUID.randomUUID();
        category.slug = UUID.randomUUID().toString();
        categories.save(category);

        var book = new Book();
        book.title = "Guest Session Book";
        book.category = category;
        book.price = new BigDecimal("150000");
        book.originalPrice = new BigDecimal("200000");
        book.stock = 5;
        book.status = "ACTIVE";
        book.coverUrl = "";
        book.rating = new BigDecimal("4.5");
        return books.save(book);
    }

    private String sessionId(CookieManager cookies) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(cookie -> cookie.getName().equals("JSESSIONID"))
                .findFirst().orElseThrow().getValue();
    }

    private HttpResponse<String> send(HttpClient client, String method, String path,
                                      Object body, String token) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path))
                .timeout(Duration.ofSeconds(10))
                .header("X-Requested-With", "XMLHttpRequest");
        if (token != null)
            request.header("Authorization", "Bearer " + token);
        if (body == null)
            request.method(method, HttpRequest.BodyPublishers.noBody());
        else
            request.header("Content-Type", "application/json")
                    .method(method, HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        return client.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }
}

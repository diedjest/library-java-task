package ru.vsu.cs.uvarovdp.web;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.client.RestTestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookApiIntegrationTest {
    private static final String BOOKS = "/api/books";
    private static final String DOSTOEVSKY = BOOKS + "/0b1f6a54-6f3c-4e5b-9d57-1f0f3c9a0001";

    @Container
    private static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @LocalServerPort
    private int port;

    private RestTestClient client;

    @DynamicPropertySource
    static void databaseProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", POSTGRES::getJdbcUrl);
        registry.add("DB_USER", POSTGRES::getUsername);
        registry.add("DB_PASSWORD", POSTGRES::getPassword);
    }

    @BeforeEach
    void connect() {
        client = RestTestClient.bindToServer().baseUrl("http://127.0.0.1:" + port).build();
    }

    @Test
    void listsBooksAndSearchesByAuthorOrIsbn() {
        client.get().uri(BOOKS).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$[0].author").isEqualTo("Михаил Булгаков");

        client.get().uri(BOOKS + "?author={author}", "ДОСТОЕВ").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.length()").isEqualTo(1)
                .jsonPath("$[0].title").isEqualTo("Преступление и наказание");

        client.get().uri(BOOKS + "?isbn={isbn}", "978-5-04-116640-3").exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.length()").isEqualTo(1)
                .jsonPath("$[0].isbn").isEqualTo("9785041166403");

        client.get().uri(BOOKS + "?isbn=1111111111").exchange()
                .expectStatus().isOk().expectBody().json("[]");
    }

    @Test
    void managesBookLifecycleThroughHttp() {
        String path = createBook("9785041166441");

        client.get().uri(path).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.title").isEqualTo("Проверочная книга")
                .jsonPath("$.status").isEqualTo("AVAILABLE")
                .jsonPath("$.borrowerName").isEmpty()
                .jsonPath("$.version").isEqualTo(0);

        client.put().uri(path).contentType(MediaType.APPLICATION_JSON)
                .body(update("Исправленное название", "9785041166441", 0)).exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.title").isEqualTo("Исправленное название")
                .jsonPath("$.version").isEqualTo(1);

        post(path + "/genres", Map.of("genre", "История"))
                .expectStatus().isOk()
                .expectBody().jsonPath("$.genres[1]").isEqualTo("История")
                .jsonPath("$.version").isEqualTo(2);

        post(path + "/borrow", Map.of("borrowerName", "  Анна Смирнова  "))
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("BORROWED")
                .jsonPath("$.borrowerName").isEqualTo("Анна Смирнова");

        expectProblem(client.delete().uri(path).exchange(), 409, "DELETE_BORROWED_BOOK");
        expectProblem(post(path + "/borrow", Map.of("borrowerName", "Иван")), 409, "BOOK_NOT_AVAILABLE");

        post(path + "/return", Map.of("version", 3))
                .expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("AVAILABLE")
                .jsonPath("$.borrowerName").isEmpty()
                .jsonPath("$.version").isEqualTo(4);
        expectProblem(post(path + "/return", Map.of("version", 4)), 409, "BOOK_NOT_BORROWED");

        client.delete().uri(path).exchange().expectStatus().isNoContent().expectBody().isEmpty();
        expectProblem(client.get().uri(path).exchange(), 404, "BOOK_NOT_FOUND");
    }

    @Test
    void staleReturnDoesNotCloseNewLoan() {
        String path = createBook("9785041166496");

        post(path + "/borrow", Map.of("borrowerName", "Анна")).expectStatus().isOk()
                .expectBody().jsonPath("$.version").isEqualTo(1);
        post(path + "/return", Map.of("version", 1)).expectStatus().isOk();
        post(path + "/borrow", Map.of("borrowerName", "Иван")).expectStatus().isOk()
                .expectBody().jsonPath("$.version").isEqualTo(3);

        expectProblem(post(path + "/return", Map.of("version", 1)), 409, "CONCURRENT_UPDATE");
        expectProblem(post(path + "/return", Map.of()), 400, "VALIDATION_FAILED");

        client.get().uri(path).exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.status").isEqualTo("BORROWED")
                .jsonPath("$.borrowerName").isEqualTo("Иван")
                .jsonPath("$.version").isEqualTo(3);
    }

    @Test
    void rejectsStaleEditsAndRequiresAnIntegerVersion() {
        String isbn = "9785041166458";
        String path = createBook(isbn);

        client.put().uri(path).contentType(MediaType.APPLICATION_JSON)
                .body(update("Сохранённое название", isbn, 0)).exchange()
                .expectStatus().isOk();

        expectProblem(client.put().uri(path).contentType(MediaType.APPLICATION_JSON)
                .body(update("Устаревшее название", isbn, 0)).exchange(), 409, "CONCURRENT_UPDATE");
        expectProblem(client.put().uri(path).contentType(MediaType.APPLICATION_JSON)
                .body(book("Нет версии", isbn)).exchange(), 400, "VALIDATION_FAILED");
        expectProblem(client.put().uri(path).contentType(MediaType.APPLICATION_JSON)
                .body(update("Дробная версия", isbn, 1.5)).exchange(), 400, "INVALID_REQUEST_BODY");

        client.get().uri(path).exchange().expectStatus().isOk()
                .expectBody().jsonPath("$.title").isEqualTo("Сохранённое название")
                .jsonPath("$.version").isEqualTo(1);
    }

    @Test
    void distinguishesInvalidInputFromBusinessConflicts() {
        expectProblem(post(BOOKS, book("Дубликат", "978-5-04-116640-3")), 409, "DUPLICATE_ISBN");
        expectProblem(post(DOSTOEVSKY + "/genres", Map.of("genre", "История")), 409, "GENRE_LIMIT_EXCEEDED");
        expectProblem(post(BOOKS, book("Неверный ISBN", "ISBN")), 400, "VALIDATION_FAILED");
        expectProblem(client.get().uri(BOOKS + "?author=author&isbn=9785041166403").exchange(), 400, "VALIDATION_FAILED");
        expectProblem(client.get().uri(BOOKS + "/invalid-id").exchange(), 400, "INVALID_PARAMETER");
        expectProblem(post(BOOKS, "{"), 400, "INVALID_REQUEST_BODY");

        post(BOOKS, book(" ", "9785041166465"))
                .expectStatus().isBadRequest()
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.errors[0].field").isEqualTo("title");
    }

    @Test
    void publishesOpenApiAndSwaggerUi() {
        client.get().uri("/v3/api-docs").exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.paths['/api/books'].get").exists()
                .jsonPath("$.paths['/api/books'].post.responses['201'].content['application/json'].schema").exists()
                .jsonPath("$.paths['/api/books/{id}'].put").exists()
                .jsonPath("$.paths['/api/books/{id}'].delete.responses['204']").exists()
                .jsonPath("$.paths['/api/books/{id}/genres'].post").exists()
                .jsonPath("$.paths['/api/books/{id}/borrow'].post").exists()
                .jsonPath("$.paths['/api/books/{id}/return'].post").exists();

        client.get().uri("/swagger-ui/index.html").exchange().expectStatus().isOk();
    }

    private String createBook(String isbn) {
        URI location = post(BOOKS, book("Проверочная книга", isbn))
                .expectStatus().isCreated()
                .expectHeader().exists("Location")
                .expectBody().jsonPath("$.isbn").isEqualTo(isbn)
                .returnResult().getResponseHeaders().getLocation();
        String path = Objects.requireNonNull(location).getPath();
        assertThat(path).matches(BOOKS + "/[0-9a-f-]{36}");
        return path;
    }

    private RestTestClient.ResponseSpec post(String path, Object body) {
        return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body).exchange();
    }

    private static void expectProblem(RestTestClient.ResponseSpec response, int status, String code) {
        response.expectStatus().isEqualTo(status)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody().jsonPath("$.status").isEqualTo(status)
                .jsonPath("$.code").isEqualTo(code)
                .jsonPath("$.detail").isNotEmpty();
    }

    private static Map<String, Object> book(String title, String isbn) {
        return Map.of("title", title, "isbn", isbn, "author", "Тестовый Яковлев", "genres", List.of("Роман"));
    }

    private static Map<String, Object> update(String title, String isbn, Number version) {
        return Map.of("title", title, "isbn", isbn, "author", "Тестовый Яковлев", "genres", List.of("Роман"), "version", version);
    }
}

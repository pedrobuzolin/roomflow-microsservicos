package br.com.roomflow.apitests;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static io.restassured.RestAssured.given;
import static org.hamcrest.Matchers.*;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/** A documentação OpenAPI é pública e tem de refletir as rotas e a segurança de cada serviço. */
class DocumentacaoApiTest extends ApiTestBase {

    static Stream<Arguments> servicos() {
        return Stream.of(
                arguments("usuarios-ms", USUARIOS_URL, "/api/v1/auth/login"),
                arguments("salas-ms", SALAS_URL, "/api/v1/salas"),
                arguments("reservas-ms", RESERVAS_URL, "/api/v1/reservas"));
    }

    @DisplayName("Dado um serviço no ar, então o JSON OpenAPI é público e descreve as rotas")
    @ParameterizedTest(name = "{0}")
    @MethodSource("servicos")
    void apiDocsDescreveAsRotas(String nome, String url, String rotaEsperada) {
        given().baseUri(url)
                .when().get("/v3/api-docs")
                .then()
                .statusCode(200)
                .body("openapi", startsWith("3."))
                .body("info.title", containsString(nome))
                .body("paths", hasKey(rotaEsperada));
    }

    @DisplayName("Dado um serviço no ar, então a documentação declara o esquema de segurança Bearer")
    @ParameterizedTest(name = "{0}")
    @MethodSource("servicos")
    void documentaOEsquemaBearer(String nome, String url, String rotaEsperada) {
        given().baseUri(url)
                .when().get("/v3/api-docs")
                .then()
                .statusCode(200)
                .body("components.securitySchemes.bearerAuth.scheme", equalTo("bearer"))
                .body("components.securitySchemes.bearerAuth.bearerFormat", equalTo("JWT"));
    }

    @DisplayName("Dado um serviço no ar, então a página do Swagger UI abre sem token")
    @ParameterizedTest(name = "{0}")
    @MethodSource("servicos")
    void swaggerUiAbreSemToken(String nome, String url, String rotaEsperada) {
        given().baseUri(url)
                .when().get("/swagger-ui.html")
                .then()
                .statusCode(200)
                .contentType(containsString("text/html"));
    }
}

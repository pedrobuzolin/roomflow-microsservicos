package br.com.roomflow.apitests;

import io.restassured.http.ContentType;
import io.restassured.response.Response;
import io.restassured.specification.RequestSpecification;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.UUID;

import static io.restassured.RestAssured.given;

/**
 * Base dos testes de API. Eles rodam contra os serviços já no ar (docker compose up),
 * como um cliente de verdade: só HTTP, sem acesso ao código nem ao banco.
 */
abstract class ApiTestBase {
    static final String USUARIOS_URL = config("USUARIOS_URL", "http://localhost:8082");
    static final String SALAS_URL = config("SALAS_URL", "http://localhost:8083");
    static final String RESERVAS_URL = config("RESERVAS_URL", "http://localhost:8084");

    private static String tokenAdmin;

    /** Um usuário comum criado para o teste, já com o token de login. */
    record Conta(long id, String email, String senha, String token) {
    }

    // ---------- configuração ----------

    static String config(String nome, String padrao) {
        String valor = System.getProperty(nome);
        if (valor == null || valor.isBlank()) {
            valor = System.getenv(nome);
        }
        return (valor == null || valor.isBlank()) ? padrao : valor;
    }

    static String obrigatoria(String nome) {
        String valor = config(nome, null);
        if (valor == null) {
            throw new IllegalStateException(
                    "Defina a variável de ambiente " + nome + ", a mesma usada para subir o docker compose.");
        }
        return valor;
    }

    // ---------- requisições ----------

    static RequestSpecification usuarios() {
        return given().baseUri(USUARIOS_URL).contentType(ContentType.JSON);
    }

    static RequestSpecification salas() {
        return given().baseUri(SALAS_URL).contentType(ContentType.JSON);
    }

    static RequestSpecification reservas() {
        return given().baseUri(RESERVAS_URL).contentType(ContentType.JSON);
    }

    static String bearer(String token) {
        return "Bearer " + token;
    }

    // ---------- autenticação ----------

    static synchronized String tokenAdmin() {
        if (tokenAdmin == null) {
            tokenAdmin = login(obrigatoria("ADMIN_EMAIL"), obrigatoria("ADMIN_SENHA"));
        }
        return tokenAdmin;
    }

    static String login(String email, String senha) {
        return usuarios()
                .body("{\"email\":\"%s\",\"senha\":\"%s\"}".formatted(email, senha))
                .when().post("/api/v1/auth/login")
                .then().statusCode(200)
                .extract().path("accessToken");
    }

    static Conta novaConta() {
        String sufixo = UUID.randomUUID().toString().substring(0, 8);
        String email = "api-" + sufixo + "@teste.com";
        String senha = "senha-" + sufixo;
        Response cadastro = usuarios()
                .body("{\"nome\":\"Usuario Api %s\",\"email\":\"%s\",\"senha\":\"%s\"}".formatted(sufixo, email, senha))
                .when().post("/api/v1/usuarios");
        cadastro.then().statusCode(201);
        return new Conta(idDoLocation(cadastro), email, senha, login(email, senha));
    }

    // ---------- salas ----------

    static long novaSala() {
        String nome = "Sala Api " + UUID.randomUUID().toString().substring(0, 8);
        Response cadastro = salas()
                .header("Authorization", bearer(tokenAdmin()))
                .body("{\"nome\":\"%s\",\"capacidade\":10}".formatted(nome))
                .when().post("/api/v1/salas");
        cadastro.then().statusCode(201);
        return idDoLocation(cadastro);
    }

    // ---------- reservas ----------

    /** Dia 30 a partir de hoje, na hora indicada. Sempre no futuro, e cada teste usa uma sala própria. */
    static LocalDateTime horario(int hora) {
        return LocalDate.now().plusDays(30).atTime(hora, 0);
    }

    static String iso(LocalDateTime data) {
        return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(data);
    }

    static Response reservar(String token, long salaId, long usuarioId, LocalDateTime inicio, LocalDateTime fim) {
        String corpo = "{\"salaId\":%d,\"usuarioId\":%d,\"dataInicio\":\"%s\",\"dataFim\":\"%s\"}"
                .formatted(salaId, usuarioId, iso(inicio), iso(fim));
        return reservas()
                .header("Authorization", bearer(token))
                .body(corpo)
                .when().post("/api/v1/reservas");
    }

    /** Reserva e exige 201. Devolve o id da reserva. */
    static long reservarComSucesso(String token, long salaId, long usuarioId, LocalDateTime inicio, LocalDateTime fim) {
        Response resposta = reservar(token, salaId, usuarioId, inicio, fim);
        resposta.then().statusCode(201);
        return idDoLocation(resposta);
    }

    // ---------- utilitários ----------

    /** O id do recurso criado vem no fim do header Location, como em .../api/v1/salas/7. */
    static long idDoLocation(Response resposta) {
        String location = resposta.getHeader("Location");
        return Long.parseLong(location.substring(location.lastIndexOf('/') + 1));
    }

    /** O JSON devolve números pequenos como int, então a comparação precisa de int. */
    static int numero(long id) {
        return Math.toIntExact(id);
    }
}

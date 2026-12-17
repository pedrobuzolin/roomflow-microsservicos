package br.com.roomflow.apitests;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.hamcrest.Matchers.*;

class SalasApiTest extends ApiTestBase {

    @DisplayName("Então deve executar com sucesso")
    @Nested
    class Sucesso {
        @DisplayName("Dado o administrador, então ele cadastra uma sala e qualquer usuário a consulta")
        @Test
        void administradorCadastraEUsuarioConsulta() {
            Conta conta = novaConta();
            long salaId = novaSala();

            salas()
                    .header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/salas/{id}", salaId)
                    .then()
                    .statusCode(200)
                    .body("capacidade", equalTo(10))
                    .body("ativa", equalTo(true));

            salas()
                    .header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/salas")
                    .then()
                    .statusCode(200)
                    .body("id", hasItem(numero(salaId)));
        }

        @DisplayName("Dado uma sala desativada, então ela sai da lista, continua consultável e volta quando reativada")
        @Test
        void desativaEReativa() {
            long salaId = novaSala();

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().patch("/api/v1/salas/desativar/{id}", salaId)
                    .then().statusCode(200);

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/salas")
                    .then().statusCode(200)
                    .body("id", not(hasItem(numero(salaId))));

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/salas/{id}", salaId)
                    .then().statusCode(200)
                    .body("ativa", equalTo(false));

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().patch("/api/v1/salas/ativar/{id}", salaId)
                    .then().statusCode(200);

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/salas")
                    .then().statusCode(200)
                    .body("id", hasItem(numero(salaId)));
        }

        @DisplayName("Dado o administrador, então ele atualiza nome e capacidade")
        @Test
        void administradorAtualiza() {
            long salaId = novaSala();
            String novoNome = "Sala Editada " + UUID.randomUUID().toString().substring(0, 8);

            salas().header("Authorization", bearer(tokenAdmin()))
                    .body("{\"nome\":\"%s\",\"capacidade\":25}".formatted(novoNome))
                    .when().put("/api/v1/salas/{id}", salaId)
                    .then().statusCode(200);

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/salas/{id}", salaId)
                    .then().statusCode(200)
                    .body("nome", equalTo(novoNome))
                    .body("capacidade", equalTo(25));
        }
    }

    @DisplayName("Então deve falhar")
    @Nested
    class Falha {
        @DisplayName("Dado um nome já usado, então responde 409")
        @Test
        void nomeDuplicado() {
            String nome = "Sala Duplicada " + UUID.randomUUID().toString().substring(0, 8);
            String corpo = "{\"nome\":\"%s\",\"capacidade\":8}".formatted(nome);

            salas().header("Authorization", bearer(tokenAdmin()))
                    .body(corpo)
                    .when().post("/api/v1/salas")
                    .then().statusCode(201);

            salas().header("Authorization", bearer(tokenAdmin()))
                    .body(corpo)
                    .when().post("/api/v1/salas")
                    .then().statusCode(409);
        }

        @DisplayName("Dado um usuário comum, então ele não cadastra nem desativa salas")
        @Test
        void usuarioComumNaoAdministra() {
            Conta conta = novaConta();
            long salaId = novaSala();

            salas().header("Authorization", bearer(conta.token()))
                    .body("{\"nome\":\"Sala Proibida\",\"capacidade\":5}")
                    .when().post("/api/v1/salas")
                    .then().statusCode(403);

            salas().header("Authorization", bearer(conta.token()))
                    .when().patch("/api/v1/salas/desativar/{id}", salaId)
                    .then().statusCode(403);
        }

        @DisplayName("Dado uma chamada sem token, então responde 401")
        @Test
        void semToken() {
            salas()
                    .when().get("/api/v1/salas")
                    .then().statusCode(401);
        }

        @DisplayName("Dado um id inexistente, então responde 404")
        @Test
        void salaInexistente() {
            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/salas/{id}", 999999999)
                    .then().statusCode(404);
        }

        @DisplayName("Dado uma capacidade que não é positiva, então responde 400")
        @Test
        void capacidadeInvalida() {
            salas().header("Authorization", bearer(tokenAdmin()))
                    .body("{\"nome\":\"Sala Invalida " + System.nanoTime() + "\",\"capacidade\":0}")
                    .when().post("/api/v1/salas")
                    .then().statusCode(400);
        }
    }
}

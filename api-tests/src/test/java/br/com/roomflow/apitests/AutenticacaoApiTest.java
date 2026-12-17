package br.com.roomflow.apitests;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.*;

class AutenticacaoApiTest extends ApiTestBase {

    @DisplayName("Então deve executar com sucesso")
    @Nested
    class Sucesso {
        @DisplayName("Dado um cadastro novo, então o login devolve um JWT Bearer de 60 minutos")
        @Test
        void cadastraELogaComJwt() {
            Conta conta = novaConta();

            usuarios()
                    .body("{\"email\":\"%s\",\"senha\":\"%s\"}".formatted(conta.email(), conta.senha()))
                    .when().post("/api/v1/auth/login")
                    .then()
                    .statusCode(200)
                    .body("accessToken", not(emptyOrNullString()))
                    .body("tokenType", equalTo("Bearer"))
                    .body("expiresIn", equalTo(3600));
        }

        @DisplayName("Dado um usuário comum, então ele consulta o próprio cadastro")
        @Test
        void usuarioVeOProprioCadastro() {
            Conta conta = novaConta();

            usuarios()
                    .header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/usuarios/{id}", conta.id())
                    .then()
                    .statusCode(200)
                    .body("email", equalTo(conta.email()));
        }

        @DisplayName("Dado o administrador, então ele lista os usuários e consulta o de outra pessoa")
        @Test
        void administradorTemAcessoTotal() {
            Conta conta = novaConta();

            usuarios()
                    .header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/usuarios")
                    .then()
                    .statusCode(200)
                    .body("email", hasItem(conta.email()));

            usuarios()
                    .header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/usuarios/{id}", conta.id())
                    .then()
                    .statusCode(200);
        }

        @DisplayName("Dado um usuário comum, então ele atualiza o próprio nome")
        @Test
        void usuarioAtualizaOProprioNome() {
            Conta conta = novaConta();

            usuarios()
                    .header("Authorization", bearer(conta.token()))
                    .body("{\"nome\":\"Nome Novo\",\"email\":\"%s\"}".formatted(conta.email()))
                    .when().put("/api/v1/usuarios/{id}", conta.id())
                    .then().statusCode(200);

            usuarios()
                    .header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/usuarios/{id}", conta.id())
                    .then()
                    .statusCode(200)
                    .body("nome", equalTo("Nome Novo"));
        }

        @DisplayName("Dado um usuário removido, então ele responde 404 e não consegue mais entrar")
        @Test
        void usuarioRemovidoSomeEnaoEntra() {
            Conta conta = novaConta();

            usuarios()
                    .header("Authorization", bearer(conta.token()))
                    .when().delete("/api/v1/usuarios/{id}", conta.id())
                    .then().statusCode(204);

            usuarios()
                    .header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/usuarios/{id}", conta.id())
                    .then().statusCode(404);

            usuarios()
                    .body("{\"email\":\"%s\",\"senha\":\"%s\"}".formatted(conta.email(), conta.senha()))
                    .when().post("/api/v1/auth/login")
                    .then().statusCode(401);
        }
    }

    @DisplayName("Então deve falhar")
    @Nested
    class Falha {
        @DisplayName("Dado uma senha errada, então responde 401")
        @Test
        void senhaErrada() {
            Conta conta = novaConta();

            usuarios()
                    .body("{\"email\":\"%s\",\"senha\":\"senha-errada-123\"}".formatted(conta.email()))
                    .when().post("/api/v1/auth/login")
                    .then().statusCode(401);
        }

        @DisplayName("Dado um e-mail que não existe, então responde o mesmo 401")
        @Test
        void emailInexistente() {
            usuarios()
                    .body("{\"email\":\"ninguem-" + System.nanoTime() + "@teste.com\",\"senha\":\"qualquer-senha-123\"}")
                    .when().post("/api/v1/auth/login")
                    .then().statusCode(401);
        }

        @DisplayName("Dado um e-mail já cadastrado, então responde 409")
        @Test
        void emailDuplicado() {
            Conta conta = novaConta();

            usuarios()
                    .body("{\"nome\":\"Outro\",\"email\":\"%s\",\"senha\":\"outra-senha-123\"}".formatted(conta.email()))
                    .when().post("/api/v1/usuarios")
                    .then().statusCode(409);
        }

        @DisplayName("Dado uma senha com menos de 8 caracteres, então responde 400")
        @Test
        void senhaCurta() {
            usuarios()
                    .body("{\"nome\":\"Curta\",\"email\":\"curta-" + System.nanoTime() + "@teste.com\",\"senha\":\"1234567\"}")
                    .when().post("/api/v1/usuarios")
                    .then().statusCode(400);
        }

        @DisplayName("Dado uma chamada sem token, então responde 401")
        @Test
        void semToken() {
            usuarios()
                    .when().get("/api/v1/usuarios")
                    .then().statusCode(401);
        }

        @DisplayName("Dado um token adulterado, então responde 401")
        @Test
        void tokenAdulterado() {
            Conta conta = novaConta();

            usuarios()
                    .header("Authorization", bearer(conta.token() + "x"))
                    .when().get("/api/v1/usuarios/{id}", conta.id())
                    .then().statusCode(401);
        }

        @DisplayName("Dado um usuário comum, então ele não lista os usuários")
        @Test
        void usuarioComumNaoListaUsuarios() {
            Conta conta = novaConta();

            usuarios()
                    .header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/usuarios")
                    .then().statusCode(403);
        }

        @DisplayName("Dado um usuário comum, então ele não consulta o cadastro de outra pessoa")
        @Test
        void usuarioComumNaoVeOutro() {
            Conta dono = novaConta();
            Conta outro = novaConta();

            usuarios()
                    .header("Authorization", bearer(outro.token()))
                    .when().get("/api/v1/usuarios/{id}", dono.id())
                    .then().statusCode(403);
        }
    }
}

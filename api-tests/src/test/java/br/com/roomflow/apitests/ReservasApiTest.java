package br.com.roomflow.apitests;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.*;

/**
 * Passam pelo reservas-ms, que chama o usuarios-ms e o salas-ms repassando o token.
 * Por isso estes testes também provam a comunicação entre os três serviços.
 */
class ReservasApiTest extends ApiTestBase {

    @DisplayName("Então deve executar com sucesso")
    @Nested
    class Sucesso {
        @DisplayName("Dado um usuário comum, então ele reserva para si mesmo e consulta a reserva")
        @Test
        void usuarioReservaParaSiMesmo() {
            Conta conta = novaConta();
            long salaId = novaSala();

            long reservaId = reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(10));

            reservas().header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/reservas/{id}", reservaId)
                    .then()
                    .statusCode(200)
                    .body("statusReserva", equalTo("ATIVA"))
                    .body("salaId", equalTo(numero(salaId)))
                    .body("usuarioId", equalTo(numero(conta.id())));
        }

        @DisplayName("Dado reservas consecutivas na mesma sala, então as duas são aceitas")
        @Test
        void aceitaReservasConsecutivas() {
            Conta conta = novaConta();
            long salaId = novaSala();

            reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(10));
            reservarComSucesso(conta.token(), salaId, conta.id(), horario(10), horario(11));
        }

        @DisplayName("Dado uma reserva cancelada, então o horário volta a ficar livre")
        @Test
        void cancelamentoLiberaOHorario() {
            Conta conta = novaConta();
            long salaId = novaSala();
            long reservaId = reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(10));

            reservas().header("Authorization", bearer(conta.token()))
                    .when().patch("/api/v1/reservas/cancelar/{id}", reservaId)
                    .then().statusCode(200);

            reservas().header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/reservas/{id}", reservaId)
                    .then().statusCode(200)
                    .body("statusReserva", equalTo("CANCELADA"));

            reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(10));
        }

        @DisplayName("Dado o administrador, então ele consulta e cancela a reserva de outra pessoa")
        @Test
        void administradorAcessaReservaDeOutro() {
            Conta conta = novaConta();
            long salaId = novaSala();
            long reservaId = reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(10));

            reservas().header("Authorization", bearer(tokenAdmin()))
                    .when().get("/api/v1/reservas/{id}", reservaId)
                    .then().statusCode(200);

            reservas().header("Authorization", bearer(tokenAdmin()))
                    .when().patch("/api/v1/reservas/cancelar/{id}", reservaId)
                    .then().statusCode(200);
        }

        @DisplayName("Dado uma sala reservada no período, então ela não aparece entre as disponíveis")
        @Test
        void salaReservadaNaoEstaDisponivel() {
            Conta conta = novaConta();
            long salaReservada = novaSala();
            long salaLivre = novaSala();
            reservarComSucesso(conta.token(), salaReservada, conta.id(), horario(14), horario(15));

            reservas().header("Authorization", bearer(conta.token()))
                    .queryParam("dataInicio", iso(horario(14)))
                    .queryParam("dataFim", iso(horario(15)))
                    .queryParam("size", 1000)
                    .when().get("/api/v1/reservas/salas-disponiveis")
                    .then()
                    .statusCode(200)
                    .body("content.id", hasItem(numero(salaLivre)))
                    .body("content.id", not(hasItem(numero(salaReservada))));
        }
    }

    @DisplayName("Então deve falhar")
    @Nested
    class Falha {
        @DisplayName("Dado um período que cruza uma reserva ativa, então responde 409")
        @Test
        void periodoSobreposto() {
            Conta conta = novaConta();
            Conta outra = novaConta();
            long salaId = novaSala();
            reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(11));

            reservar(conta.token(), salaId, conta.id(), horario(10), horario(12))
                    .then().statusCode(409);

            reservar(outra.token(), salaId, outra.id(), horario(8), horario(10))
                    .then().statusCode(409);
        }

        @DisplayName("Dado um usuário comum reservando em nome de outro, então responde 403")
        @Test
        void reservaEmNomeDeOutro() {
            Conta conta = novaConta();
            Conta outra = novaConta();
            long salaId = novaSala();

            reservar(conta.token(), salaId, outra.id(), horario(9), horario(10))
                    .then().statusCode(403);
        }

        @DisplayName("Dado a reserva de outra pessoa, então o usuário comum não a consulta nem a cancela")
        @Test
        void naoAcessaReservaDeOutro() {
            Conta dona = novaConta();
            Conta outra = novaConta();
            long salaId = novaSala();
            long reservaId = reservarComSucesso(dona.token(), salaId, dona.id(), horario(9), horario(10));

            reservas().header("Authorization", bearer(outra.token()))
                    .when().get("/api/v1/reservas/{id}", reservaId)
                    .then().statusCode(403);

            reservas().header("Authorization", bearer(outra.token()))
                    .when().patch("/api/v1/reservas/cancelar/{id}", reservaId)
                    .then().statusCode(403);
        }

        @DisplayName("Dado uma reserva já cancelada, então cancelar de novo responde 409")
        @Test
        void cancelarDuasVezes() {
            Conta conta = novaConta();
            long salaId = novaSala();
            long reservaId = reservarComSucesso(conta.token(), salaId, conta.id(), horario(9), horario(10));

            reservas().header("Authorization", bearer(conta.token()))
                    .when().patch("/api/v1/reservas/cancelar/{id}", reservaId)
                    .then().statusCode(200);

            reservas().header("Authorization", bearer(conta.token()))
                    .when().patch("/api/v1/reservas/cancelar/{id}", reservaId)
                    .then().statusCode(409);
        }

        @DisplayName("Dado uma sala inativa, então responde 400")
        @Test
        void salaInativa() {
            Conta conta = novaConta();
            long salaId = novaSala();

            salas().header("Authorization", bearer(tokenAdmin()))
                    .when().patch("/api/v1/salas/desativar/{id}", salaId)
                    .then().statusCode(200);

            reservar(conta.token(), salaId, conta.id(), horario(9), horario(10))
                    .then().statusCode(400);
        }

        @DisplayName("Dado um usuário que não existe, então responde 404")
        @Test
        void usuarioInexistente() {
            long salaId = novaSala();

            reservar(tokenAdmin(), salaId, 999999999L, horario(9), horario(10))
                    .then().statusCode(404);
        }

        @DisplayName("Dado uma sala que não existe, então responde 404")
        @Test
        void salaInexistente() {
            Conta conta = novaConta();

            reservar(conta.token(), 999999999L, conta.id(), horario(9), horario(10))
                    .then().statusCode(404);
        }

        @DisplayName("Dado um período com o fim antes do início, então responde 400")
        @Test
        void periodoInvertido() {
            Conta conta = novaConta();
            long salaId = novaSala();

            reservar(conta.token(), salaId, conta.id(), horario(11), horario(10))
                    .then().statusCode(400);
        }

        @DisplayName("Dado uma chamada sem token, então responde 401")
        @Test
        void semToken() {
            reservas()
                    .when().get("/api/v1/reservas/{id}", 1)
                    .then().statusCode(401);
        }

        @DisplayName("Dado um usuário comum, então ele não lista todas as reservas")
        @Test
        void usuarioComumNaoListaTudo() {
            Conta conta = novaConta();

            reservas().header("Authorization", bearer(conta.token()))
                    .when().get("/api/v1/reservas")
                    .then().statusCode(403);
        }
    }
}

package com.exemplo.agendamento.support;

import com.jayway.jsonpath.JsonPath;
import com.jayway.jsonpath.JsonPathException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Dispara várias requisições ao mesmo tempo: cada uma roda na sua thread, todas esperam prontas e são
 * liberadas juntas por um latch. Exceções lançadas dentro das threads viram falha do teste (nunca são engolidas).
 */
public final class Disparo {

    private static final long ESPERA_MAXIMA_SEGUNDOS = 60;

    private Disparo() {
    }

    @FunctionalInterface
    public interface Requisicao {
        ResultActions executar(int indice) throws Exception;
    }

    /** Resultado de uma requisição: status HTTP e, quando houver (ProblemDetail), title e detail do corpo. */
    public record Resposta(int status, String title, String detail) {

        public boolean sucesso() {
            return status >= 200 && status < 300;
        }

        public boolean erroDoServidor() {
            return status >= 500;
        }

        public boolean conflito() {
            return status == 409;
        }

        @Override
        public String toString() {
            return status + (title == null ? "" : " " + title) + (detail == null ? "" : " - " + detail);
        }
    }

    public static final String MEDICO_OCUPADO = "O médico já possui consulta agendada nesse horário";
    public static final String PACIENTE_OCUPADO = "O paciente já possui consulta agendada nesse horário";

    /** Nenhuma resposta 5xx: disputa por horário nunca pode virar erro interno nem indisponibilidade. */
    public static void afirmarSemErroDoServidor(List<Resposta> respostas) {
        assertThat(respostas).allSatisfy(r -> assertThat(r.erroDoServidor())
                .as("resposta 5xx inesperada: %s", r).isFalse());
    }

    /**
     * Todo 409 é conflito de NEGÓCIO (title "Conflito" e detail entre os esperados), nunca "Conflito de concorrência"
     * (lock timeout / optimistic lock).
     */
    public static void afirmarConflitosDeNegocio(List<Resposta> respostas, String... detalhesAceitos) {
        assertThat(respostas).filteredOn(Resposta::conflito).allSatisfy(r -> {
            assertThat(r.title()).as("title do 409: %s", r).isEqualTo("Conflito");
            assertThat(r.detail()).as("detail do 409: %s", r).isIn((Object[]) detalhesAceitos);
        });
    }

    /** Respostas na mesma ordem dos índices (0 .. quantidade - 1). */
    public static List<Resposta> disparar(int quantidade, Requisicao requisicao) throws InterruptedException {
        CountDownLatch prontas = new CountDownLatch(quantidade);
        CountDownLatch largada = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(quantidade);
        try {
            List<Future<Resposta>> futuros = new ArrayList<>();
            for (int i = 0; i < quantidade; i++) {
                int indice = i;
                futuros.add(pool.submit(() -> {
                    prontas.countDown();
                    largada.await();
                    return resposta(requisicao.executar(indice).andReturn().getResponse());
                }));
            }
            if (!prontas.await(ESPERA_MAXIMA_SEGUNDOS, TimeUnit.SECONDS)) {
                throw new AssertionError("As threads do disparo não ficaram prontas a tempo");
            }
            largada.countDown();

            List<Resposta> respostas = new ArrayList<>();
            AssertionError falha = null;
            for (int i = 0; i < futuros.size(); i++) {
                try {
                    respostas.add(futuros.get(i).get(ESPERA_MAXIMA_SEGUNDOS, TimeUnit.SECONDS));
                } catch (ExecutionException | TimeoutException e) {
                    Throwable causa = e instanceof ExecutionException ? e.getCause() : e;
                    if (falha == null) {
                        falha = new AssertionError("Requisição " + i + " falhou dentro da thread: " + causa, causa);
                    } else {
                        falha.addSuppressed(causa);
                    }
                }
            }
            if (falha != null) {
                throw falha;
            }
            return respostas;
        } finally {
            pool.shutdownNow();
        }
    }

    private static Resposta resposta(MockHttpServletResponse resposta) throws Exception {
        String corpo = resposta.getContentAsString(StandardCharsets.UTF_8);
        return new Resposta(resposta.getStatus(), campo(corpo, "$.title"), campo(corpo, "$.detail"));
    }

    /** Corpo vazio, que não é JSON ou sem o campo (ex.: respostas 2xx) resulta em {@code null}. */
    private static String campo(String corpo, String caminho) {
        if (corpo == null || corpo.isBlank()) {
            return null;
        }
        try {
            Object valor = JsonPath.read(corpo, caminho);
            return valor == null ? null : valor.toString();
        } catch (JsonPathException e) {
            return null;
        }
    }
}

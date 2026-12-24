package dev.buildlink.http;

import java.util.Map;
import java.util.Optional;

/** Consultas e ações do visualizador. */
public interface Api {
    /**
     * Responde à consulta, ou devolve vazio quando nada mudou desde a última.
     *
     * @throws IllegalArgumentException quando a consulta é inválida
     */
    Optional<Reply> get(String path, Map<String, String> query) throws Exception;

    /**
     * Executa uma ação do jogador sobre uma proposta.
     *
     * @throws IllegalArgumentException quando a ação é inválida
     */
    void post(String path, String body) throws Exception;

    /**
     * Recebe um arquivo do jogador e responde com o resultado.
     *
     * @throws IllegalArgumentException quando o arquivo não serve
     */
    Reply upload(String path, Map<String, String> query, byte[] file) throws Exception;
}

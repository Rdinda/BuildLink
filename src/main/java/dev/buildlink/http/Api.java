package dev.buildlink.http;

import java.util.Map;
import java.util.Optional;

/** Consultas e ações do visualizador. */
public interface Api {
    /**
     * Devolve o JSON da consulta, ou vazio quando nada mudou desde a última.
     *
     * @throws IllegalArgumentException quando a consulta é inválida
     */
    Optional<String> get(String path, Map<String, String> query) throws Exception;

    /**
     * Executa uma ação do jogador sobre uma proposta.
     *
     * @throws IllegalArgumentException quando a ação é inválida
     */
    void post(String path, String body) throws Exception;

    /**
     * Recebe um arquivo do jogador e devolve o JSON do resultado.
     *
     * @throws IllegalArgumentException quando o arquivo não serve
     */
    String upload(String path, Map<String, String> query, byte[] file) throws Exception;
}

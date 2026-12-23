package dev.buildlink.http;

import java.util.Map;
import java.util.Optional;

/** Consultas do visualizador. */
public interface Api {
    /**
     * Devolve o JSON da consulta, ou vazio quando nada mudou desde a última.
     *
     * @throws IllegalArgumentException quando a consulta é inválida
     */
    Optional<String> get(String path, Map<String, String> query) throws Exception;
}

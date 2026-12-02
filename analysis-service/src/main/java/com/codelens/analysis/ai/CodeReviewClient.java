package com.codelens.analysis.ai;

/**
 * Puerto hacia el modelo de lenguaje. El revisor solo conoce esta interfaz, lo
 * que permite probar la logica de seleccion y fusion sin llamar a la API.
 */
public interface CodeReviewClient {

    /**
     * Revisa un archivo ya preparado (numerado, con los hallazgos estaticos).
     *
     * @throws AiReviewException si la respuesta no se puede usar (rechazo, truncada...)
     */
    ReviewResult review(String userMessage);

    /** Modelo configurado, para los logs y la descripcion del motor. */
    String model();
}

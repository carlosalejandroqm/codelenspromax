package com.codelens.analysis.ai;

/**
 * Respuesta de la IA para un archivo, con lo que costo.
 *
 * @param review       revision estructurada
 * @param model        modelo que respondio (si hubo reintento por rechazo, puede no ser el configurado)
 * @param inputTokens  tokens de entrada
 * @param outputTokens tokens de salida, razonamiento incluido
 */
public record ReviewResult(FileReview review, String model, long inputTokens, long outputTokens) {
}

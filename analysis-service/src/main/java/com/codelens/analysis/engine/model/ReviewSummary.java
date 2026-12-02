package com.codelens.analysis.engine.model;

import java.util.List;

/**
 * Lo que hizo una etapa de revision (la IA) en un analisis, para poder
 * explicarlo en el reporte en lugar de dejarlo solo en los logs.
 *
 * @param reviewer       id del revisor
 * @param model          modelo que respondio (puede diferir del configurado si hubo reintento)
 * @param filesSelected  archivos elegidos para revisar
 * @param filesReviewed  archivos con respuesta valida
 * @param filesFailed    archivos cuya revision fallo (rechazo, red, credenciales...)
 * @param filesTimedOut  archivos que no terminaron dentro del presupuesto de tiempo
 * @param judged         hallazgos de las reglas enviados a juzgar (de los archivos revisados)
 * @param confirmed      de esos, confirmados
 * @param dismissed      de esos, descartados como falsos positivos
 * @param unsure         de esos, sin decision
 * @param added          errores nuevos agregados
 * @param inputTokens    tokens de entrada consumidos
 * @param outputTokens   tokens de salida consumidos (incluye razonamiento)
 * @param durationMillis duracion de la etapa
 * @param reviewedFiles  rutas revisadas, en orden de relevancia
 * @param note           aviso legible si algo salio mal; null si todo fue bien
 */
public record ReviewSummary(
        String reviewer,
        String model,
        int filesSelected,
        int filesReviewed,
        int filesFailed,
        int filesTimedOut,
        int judged,
        int confirmed,
        int dismissed,
        int unsure,
        int added,
        long inputTokens,
        long outputTokens,
        long durationMillis,
        List<String> reviewedFiles,
        String note
) {
}

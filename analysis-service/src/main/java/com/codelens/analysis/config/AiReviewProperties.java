package com.codelens.analysis.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * Revision de codigo asistida por Claude.
 *
 * Es opcional: sin {@code ANTHROPIC_API_KEY} el motor funciona igual que antes,
 * solo con reglas estaticas. Con la clave, Claude revisa los archivos mas
 * relevantes, confirma o descarta los hallazgos estaticos y anade errores que
 * las reglas no pueden ver (logica, nulos, concurrencia, control de acceso...).
 */
@ConfigurationProperties(prefix = "codelens.analysis.ai")
public class AiReviewProperties {

    /** Interruptor general; aunque sea true, sin clave la revision queda apagada. */
    private boolean enabled = true;

    /** Clave de la API de Anthropic. Nunca se escribe en el codigo: llega por variable de entorno. */
    private String apiKey = "";

    /** URL base de la API; vacia = la oficial. Sirve para un proxy corporativo o un simulador local. */
    private String baseUrl = "";

    /** Modelo de Claude. */
    private String model = "claude-opus-5-5";

    /** Esfuerzo de razonamiento: low, medium, high, xhigh o max. */
    private String effort = "high";

    /** Archivos que se revisan como maximo por analisis (los mas relevantes primero). */
    private int maxFiles = 15;

    /** Archivos mas grandes que esto (en caracteres) no se envian a la IA. */
    private int maxFileChars = 60_000;

    /**
     * Perfiles de lenguaje que no se envian: documentacion, datos y archivos
     * .env (que suelen ser casi solo secretos).
     */
    private List<String> skipLanguages = List.of("generic", "markdown", "json", "css", "dotenv");

    /** Hallazgos estaticos por archivo que se le piden juzgar a la IA. */
    private int maxStaticFindingsPerFile = 40;

    /** Peticiones simultaneas a la API. */
    private int concurrency = 4;

    /**
     * Tiempo total que puede durar la revision. El analisis es sincrono y el
     * gateway corta a los 300 s, asi que lo que no termine a tiempo se descarta.
     */
    private int timeBudgetSeconds = 150;

    /** Tope de tokens de salida por archivo (incluye el razonamiento). */
    private long maxTokens = 16_000;

    /**
     * Si Claude rechaza una peticion por sus filtros de seguridad (puede pasar
     * con codigo de exploits), la API reintenta con otro modelo.
     */
    private boolean refusalFallback = true;

    public boolean isActive() {
        return enabled && apiKey != null && !apiKey.isBlank();
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public String getApiKey() { return apiKey; }
    public void setApiKey(String apiKey) { this.apiKey = apiKey; }
    public String getBaseUrl() { return baseUrl; }
    public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
    public String getModel() { return model; }
    public void setModel(String model) { this.model = model; }
    public String getEffort() { return effort; }
    public void setEffort(String effort) { this.effort = effort; }
    public int getMaxFiles() { return maxFiles; }
    public void setMaxFiles(int maxFiles) { this.maxFiles = maxFiles; }
    public int getMaxFileChars() { return maxFileChars; }
    public void setMaxFileChars(int maxFileChars) { this.maxFileChars = maxFileChars; }
    public List<String> getSkipLanguages() { return skipLanguages; }
    public void setSkipLanguages(List<String> skipLanguages) { this.skipLanguages = skipLanguages; }
    public int getMaxStaticFindingsPerFile() { return maxStaticFindingsPerFile; }
    public void setMaxStaticFindingsPerFile(int maxStaticFindingsPerFile) { this.maxStaticFindingsPerFile = maxStaticFindingsPerFile; }
    public int getConcurrency() { return concurrency; }
    public void setConcurrency(int concurrency) { this.concurrency = concurrency; }
    public int getTimeBudgetSeconds() { return timeBudgetSeconds; }
    public void setTimeBudgetSeconds(int timeBudgetSeconds) { this.timeBudgetSeconds = timeBudgetSeconds; }
    public long getMaxTokens() { return maxTokens; }
    public void setMaxTokens(long maxTokens) { this.maxTokens = maxTokens; }
    public boolean isRefusalFallback() { return refusalFallback; }
    public void setRefusalFallback(boolean refusalFallback) { this.refusalFallback = refusalFallback; }
}

package com.codelens.analysis.engine.model;

/** Que hizo la revision con IA con un hallazgo. null = la IA no lo toco. */
public enum AiVerdict {
    /** Hallazgo de las reglas que la IA confirmo como real. */
    CONFIRMED,
    /** Hallazgo de las reglas que la IA descarto como falso positivo. */
    DISMISSED,
    /** Error nuevo que encontro la IA y las reglas no veian. */
    ADDED
}

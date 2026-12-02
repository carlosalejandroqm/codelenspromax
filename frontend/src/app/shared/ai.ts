import { Finding } from '../core/models/analysis.model';

/** Nombre legible de cada tipo de error que reporta la revision con IA (reglas AI-*). */
export const AI_KIND_LABEL: Record<string, string> = {
  'AI-INJECTION': 'Inyeccion',
  'AI-BROKEN-ACCESS-CONTROL': 'Control de acceso roto',
  'AI-MISSING-INPUT-VALIDATION': 'Entrada sin validar',
  'AI-INSECURE-CRYPTO': 'Criptografia insegura',
  'AI-SENSITIVE-DATA-EXPOSURE': 'Exposicion de datos sensibles',
  'AI-INSECURE-CONFIGURATION': 'Configuracion insegura',
  'AI-LOGIC-ERROR': 'Error de logica',
  'AI-NULL-DEREFERENCE': 'Acceso a valor nulo',
  'AI-RESOURCE-LEAK': 'Recurso sin cerrar',
  'AI-CONCURRENCY': 'Concurrencia',
  'AI-ERROR-HANDLING': 'Manejo de errores',
  'AI-PERFORMANCE': 'Rendimiento',
  'AI-OTHER': 'Otro',
};

const DISMISSED_PREFIX = '(Descartado por IA) ';

/** El backend antepone una marca al titulo de los descartados; en la UI ya lo dice la etiqueta. */
export function displayTitle(finding: Finding): string {
  return finding.aiVerdict === 'DISMISSED' && finding.title.startsWith(DISMISSED_PREFIX)
    ? finding.title.slice(DISMISSED_PREFIX.length)
    : finding.title;
}

export function locationOf(finding: Finding): string {
  if (!finding.filePath) {
    return 'Proyecto';
  }
  return finding.lineNumber > 0 ? `${finding.filePath}:${finding.lineNumber}` : finding.filePath;
}

/** 12900 -> "12.9K", para conteos grandes en tiles. */
export function compactNumber(value: number): string {
  if (value >= 1_000_000) return (value / 1_000_000).toFixed(1).replace(/\.0$/, '') + 'M';
  if (value >= 10_000) return Math.round(value / 1000) + 'K';
  if (value >= 1000) return (value / 1000).toFixed(1).replace(/\.0$/, '') + 'K';
  return String(value);
}

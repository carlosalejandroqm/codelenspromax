export type Severity = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW' | 'INFO';

export type FindingCategory =
  | 'SECURITY'
  | 'SECRET'
  | 'DEPENDENCY'
  | 'MAINTAINABILITY'
  | 'CONFIGURATION'
  | 'TECHNICAL_DEBT';

export type AnalysisStatus = 'PENDING' | 'RUNNING' | 'COMPLETED' | 'FAILED';

/** Que hizo la revision con IA con un hallazgo; null = no lo toco. */
export type AiVerdict = 'CONFIRMED' | 'DISMISSED' | 'ADDED';

/** Como intervino la IA en un analisis (null si se hizo solo con reglas). */
export interface AiReview {
  model: string;
  filesSelected: number;
  filesReviewed: number;
  filesFailed: number;
  filesTimedOut: number;
  /** Hallazgos de las reglas enviados a juzgar. */
  judged: number;
  confirmed: number;
  dismissed: number;
  unsure: number;
  /** Errores nuevos que las reglas no veian. */
  added: number;
  inputTokens: number;
  outputTokens: number;
  durationMillis: number;
  reviewedFiles: string[];
  /** Aviso si parte de la revision fallo. */
  note: string | null;
  /** Notas que habria tenido el analisis solo con reglas. */
  scoreBefore: { overallScore: number; securityScore: number; healthScore: number; grade: string } | null;
}

/** Reparto de un lenguaje en el proyecto analizado. */
export interface LanguageStat {
  language: string;
  files: number;
  codeLines: number;
  percentage: number;
}

/** Resumen agregado de un analisis. */
export interface Analysis {
  id: string;
  sourceId: string;
  projectName: string;
  status: AnalysisStatus;
  startedAt: string;
  completedAt: string | null;
  durationMillis: number;
  filesAnalyzed: number;
  totalLines: number;
  codeLines: number;
  commentLines: number;
  blankLines: number;
  securityScore: number;
  healthScore: number;
  overallScore: number;
  grade: string;
  riskLevel: Severity;
  criticalCount: number;
  highCount: number;
  mediumCount: number;
  lowCount: number;
  infoCount: number;
  securityFindings: number;
  secretFindings: number;
  dependencyFindings: number;
  maintainabilityFindings: number;
  technicalDebtFindings: number;
  duplicationRatio: number;
  avgComplexity: number;
  maxComplexity: number;
  testFileRatio: number;
  todoCount: number;
  declaredDependencies: number;
  subScores: Record<string, number>;
  languages: LanguageStat[];
  errorMessage: string | null;
  ai: AiReview | null;
}

/** Hallazgo individual detectado por el motor. */
export interface Finding {
  id: number;
  ruleId: string;
  title: string;
  description: string;
  category: FindingCategory;
  severity: Severity;
  confidence: number;
  cwe: string | null;
  owasp: string | null;
  filePath: string | null;
  lineNumber: number;
  evidence: string | null;
  language: string | null;
  remediation: string | null;
  aiVerdict: AiVerdict | null;
  aiNote: string | null;
  /** Severidad antes de que la IA lo descartara. */
  originalSeverity: Severity | null;
}

export interface AnalysisDetail {
  analysis: Analysis;
  findings: Finding[];
}

/** Cobertura del motor: demuestra que las reglas son configurables. */
export interface EngineInfo {
  activeAnalyzers: string[];
  languageProfiles: number;
  activeRules: number;
  advisories: number;
  manifestFormats: number;
  ruleLoadErrors: string[];
  /** Modelo de Claude que revisa el codigo; null si la revision con IA esta apagada. */
  aiModel: string | null;
}

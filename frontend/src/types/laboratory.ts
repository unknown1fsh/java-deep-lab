export type ModuleStatus = 'AVAILABLE' | 'PARTIAL' | 'PLANNED'

export interface CatalogModule {
  id: string
  title: string
  icon: string
  phase: number
  status: ModuleStatus
  description: string
  laboratoryIds: string[]
}

export interface CatalogGroup {
  id: string
  title: string
  modules: CatalogModule[]
}

export interface LaboratoryCatalog {
  version: string
  groups: CatalogGroup[]
}

export interface ScenarioParameter {
  name: string
  label: string
  type: 'text' | 'number' | 'select' | 'password'
  defaultValue: string | null
  options: string[] | null
  description: string | null
}

export type Actor = 'admin' | 'manager' | 'customer' | 'auditor' | 'anonymous'

export interface ScenarioStep {
  label: string
  actor: Actor
  method: 'GET' | 'POST' | 'PUT' | 'PATCH' | 'DELETE'
  path: string
  body: unknown
  expectStatus: number | null
}

export interface Mentor {
  whatHappened: string
  why: string
  underTheHood: string
  alternative: string
  productionRisk: string
  interviewAngle: string
}

export interface Scenario {
  id: string
  title: string
  kind: 'HAPPY' | 'BREAK' | 'FIX' | 'COMPARE'
  teachingStep: string
  description: string
  parameters: ScenarioParameter[]
  steps: ScenarioStep[]
  expectedEventTypes: string[]
  mentor: Mentor
}

export interface InterviewQuestion {
  level: string
  type: string
  question: string
  answer: string
  followUps: string[] | null
}

export interface Challenge {
  title: string
  description: string
  hint: string
  solution: string
}

export interface LaboratoryDefinition {
  id: string
  title: string
  category: string
  difficulty: string
  status: ModuleStatus
  description: string
  prerequisites: string[]
  learningObjectives: string[]
  theoryContent: { title: string; body: string }[]
  scenarios: Scenario[]
  expectedBehavior: string
  expectedErrors: string[]
  visualizations: string[]
  sourceReferences: string[]
  interviewQuestions: InterviewQuestion[]
  challenges: Challenge[]
  estimatedDuration: string
  completionCriteria: string[]
  resettable: boolean
}

export interface SourceFile {
  className: string
  path: string
  language: string
  content: string
  methodLines: Record<string, number>
}

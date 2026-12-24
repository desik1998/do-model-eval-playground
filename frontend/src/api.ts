import { EventSourceParserStream } from 'eventsource-parser/stream'

type Range = { min: number; max: number; exclusiveMin: boolean }
export type ParameterConstraints = {
  minOutputTokens: number
  defaultMaxOutputTokens: number
  temperature: Range
  topP: Range
  topK: Range
  reasoningEfforts: string[]
}
export type Model = {
  id: string
  name: string
  provider: string
  contextWindow: number
  maxOutputTokens: number
  inputUsdPerMillionTokens: number
  outputUsdPerMillionTokens: number
  supportedParameters: string[]
  exclusiveSampling: boolean
  reasoning: boolean
  reasoningEfforts: string[]
  reference: string
}
export type PlaygroundResponse = {
  parameterConstraints: ParameterConstraints
  models: Model[]
}
export type Settings = {
  maxOutputTokens: number
  temperature?: number
  topP?: number
  topK?: number
  reasoningEffort?: string
}
export type Metrics = {
  responseTimeMs: number
  ttftMs: number
  outputTokens: number | null
  estimatedCostUsd: number | null
}
export type Result = { modelId: string; response: string; metrics: Metrics }
export type Verdict = {
  similarities: string[]
  differences: string[]
  contradictions: string[]
  assessments: { modelId: string; strength: string; limitation: string }[]
  qualityWinner: string | null
  qualityReason: string
  recommended: string | null
  reason: string
  alternatives: { modelId: string; reason: string }[]
}
export type Review = { verdict: Verdict; usage: Metrics | null }
export type Winners = Record<'responseTimeMs' | 'ttftMs' | 'estimatedCostUsd', string[]>
export type Choice = { modelId: string; parameters: Settings; previousResult?: Result }
export type Request = {
  prompt: string
  models: Choice[]
  evaluation: { enabled: boolean }
}
type Data = {
  'model.started': { modelId: string }
  'model.delta': { modelId: string; content: string }
  'model.completed': Result
  'model.reused': Result
  'model.failed': { modelId: string; message: string }
  'comparison.started': { comparisonId: string; scripted: boolean }
  'metrics.completed': Winners
  'evaluation.started': { modelId: string }
  'evaluation.completed': Review
  'evaluation.failed': { message: string }
  'comparison.completed': { evaluationStatus: string; status: string }
}
type Update = { [K in keyof Data]: { event: K; data: Data[K] } }[keyof Data]
export async function compare(body: Request, update: (event: Update) => void) {
  const r = await fetch('/api/v1/comparisons', {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream, application/json',
    },
    body: JSON.stringify(body),
  })
  if (!r.ok || !r.body)
    throw new Error(
      (await r.json().catch(() => null))?.message || 'Comparison failed. Please check your settings.',
    )
  const reader = r.body
    .pipeThrough(new TextDecoderStream())
    .pipeThrough(new EventSourceParserStream())
    .getReader()
  try {
    for (;;) {
      const next = await reader.read()
      if (next.done) {
        throw new Error('Connection interrupted. Run again to refresh the results.')
      }
      const { event, data } = next.value
      update({ event, data: JSON.parse(data) } as Update)
      if (event === 'comparison.completed') return
    }
  } finally {
    await reader.cancel().catch(() => undefined)
    reader.releaseLock()
  }
}

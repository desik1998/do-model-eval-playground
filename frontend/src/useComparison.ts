import { useRef, useState } from 'react'
import { compare } from './api'
import type { Choice, Result, Settings } from './api'
import type { Row, Run } from './Results'

type Options = {
  prompt: string
  ids: string[]
  settings: (id: string) => Settings
  evaluate: boolean
  evaluatorId: string
  thinks: (id: string) => boolean
}

export function useComparison({ prompt, ids, settings, evaluate, evaluatorId, thinks }: Options) {
  const [busy, setBusy] = useState(false)
  const active = useRef(false)
  const [error, setError] = useState('')
  const [run, setRun] = useState<Run>()
  const [previous, setPrevious] = useState<Record<string, { signature: string; result: Result }>>({})

  const signature = (id: string) => JSON.stringify([prompt, id, settings(id)])
  const match = (id: string) =>
    previous[id]?.signature === signature(id) ? previous[id].result : undefined
  const missing = ids.filter((id) => !match(id)).length
  // Results stay visible after any edit until the next run. This key shows when they are stale.
  const setup = JSON.stringify([prompt, ids, ids.map(settings), evaluate])
  const stale = !!run && run.setup !== setup

  function clearError() {
    setError('')
  }

  async function execute(only?: string) {
    if (!prompt.trim() || !ids.length || active.current) return

    // Evaluation retries operate only on already completed results.
    const evaluationOnly = only === 'judge'
    const selectedIds = evaluationOnly ? ids.filter((id) => match(id)) : ids
    if (evaluationOnly && selectedIds.length < 2) return

    const choices: Choice[] = selectedIds.map((modelId) => ({
      modelId,
      parameters: settings(modelId),
      previousResult: only !== 'all' && only !== modelId ? match(modelId) : undefined,
    }))
    const evaluationEnabled = selectedIds.length > 1 && evaluate
    const rows: Record<string, Row> = evaluationOnly && run ? { ...run.rows } : {}
    for (const choice of choices) {
      rows[choice.modelId] = { state: 'Waiting', text: '', thinks: !choice.previousResult && thinks(choice.modelId) }
    }
    // Keep unsuccessful cards visible during an evaluation-only retry.
    for (const id of ids) {
      if (!rows[id]) rows[id] = { state: 'Failed', text: '', error: 'No completed response.' }
    }

    let snapshot: Run = {
      setup,
      rows,
      ids,
      judge: evaluatorId,
      evalState: evaluationEnabled ? undefined : 'DISABLED',
      scripted: evaluationOnly ? run?.scripted : undefined,
      winners: evaluationOnly ? run?.winners : undefined,
    }
    const cached = { ...previous }
    for (const choice of choices) {
      if (!choice.previousResult) delete cached[choice.modelId]
    }

    function publish() {
      setRun({ ...snapshot, rows: { ...rows } })
    }

    function updateRow(id: string, row: Row) {
      rows[id] = row
    }

    active.current = true
    setBusy(true)
    setError('')
    publish()
    let started = false
    try {
      await compare(
        { prompt, models: choices, evaluation: { enabled: evaluationEnabled } },
        (event) => {
          switch (event.event) {
            case 'comparison.started':
              started = true
              snapshot = { ...snapshot, scripted: event.data.scripted }
              break
            case 'model.delta': {
              const id = event.data.modelId
              const row = rows[id]
              if (row && (row.state === 'Waiting' || row.state === 'Streaming')) {
                updateRow(id, { ...row, state: 'Streaming', text: row.text + event.data.content })
              }
              break
            }
            case 'model.completed':
            case 'model.reused': {
              const result = event.data
              const id = result.modelId
              updateRow(id, {
                state: event.event === 'model.reused' ? 'Existing' : 'Complete',
                text: result.response,
                result,
              })
              cached[id] = { signature: signature(id), result }
              break
            }
            case 'model.failed': {
              const id = event.data.modelId
              updateRow(id, { ...rows[id], state: 'Failed', error: event.data.message })
              break
            }
            case 'metrics.completed':
              snapshot = { ...snapshot, winners: event.data }
              break
            case 'evaluation.started':
              snapshot = { ...snapshot, judge: event.data.modelId, evalState: 'PENDING' }
              break
            case 'evaluation.completed':
              snapshot = { ...snapshot, review: event.data, evalState: 'COMPLETED' }
              break
            case 'evaluation.failed':
              snapshot = { ...snapshot, error: event.data.message, evalState: 'FAILED' }
              break
            case 'comparison.completed':
              snapshot = { ...snapshot, evalState: event.data.evaluationStatus }
              break
          }
          publish()
        },
      )
      setPrevious(cached)
    } catch (failure) {
      setError(failure instanceof Error ? failure.message : 'Unable to connect.')
      if (!started) {
        setRun(run)
      } else {
        for (const id of selectedIds) {
          if (rows[id].state === 'Waiting' || rows[id].state === 'Streaming') {
            updateRow(id, { ...rows[id], state: 'Failed', error: 'Connection interrupted.' })
          }
        }
        if (snapshot.evalState === 'PENDING') {
          snapshot = { ...snapshot, evalState: 'FAILED', error: 'Evaluation interrupted.' }
        }
        publish()
        setPrevious(cached)
      }
    } finally {
      active.current = false
      setBusy(false)
    }
  }

  return { busy, error, run, missing, stale, clearError, execute }
}

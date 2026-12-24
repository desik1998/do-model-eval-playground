import { useState } from 'react'
import { ChevronsDownUp, ChevronsUpDown, Columns2, Rows2 } from 'lucide-react'
import type { Model, Result, Review, Winners } from './api'
import ResponseCard from './ResponseCard'
import ComparisonOverview from './ComparisonOverview'

export type Row = {
  text: string
  state: 'Waiting' | 'Streaming' | 'Complete' | 'Existing' | 'Failed'
  result?: Result
  error?: string
  // The model reasons before its first visible token, so the card shows Thinking while it waits.
  thinks?: boolean
}
export type Run = {
  setup: string
  scripted?: boolean
  rows: Record<string, Row>
  winners?: Winners
  review?: Review
  evalState?: string
  error?: string
  judge: string
  ids: string[]
}
export default function Results({
  run, models, busy, stacked, layout, retry, sample,
}: {
  run: Run
  models: Model[]
  busy: boolean
  stacked: boolean
  layout: (s: boolean) => void
  retry: (id: string) => void
  sample: boolean
}) {
  const model = (id: string) => models.find((m) => m.id === id)!
  const name = (id: string | null) => id ? model(id).name : 'No clear winner'
  const single = run.ids.length === 1
  const [closed, setClosed] = useState<Record<string, boolean>>({})
  const anyOpen = run.ids.some((id) => !closed[id])
  const setAll = (value: boolean) =>
    setClosed(Object.fromEntries(run.ids.map((id) => [id, value])))
  return (
    <>
      {sample && <small>Scripted responses · No inference charges</small>}
      <section>
        <div className="section-title">
          <h2>Model responses</h2>
          {!single && (
            <div className="flex items-center gap-3">
            {stacked && (
              <button type="button" className="link" onClick={() => setAll(anyOpen)}>
                {anyOpen ? <ChevronsDownUp size={15} /> : <ChevronsUpDown size={15} />}
                {anyOpen ? 'Collapse all' : 'Expand all'}
              </button>
            )}
            <div className="seg layout" aria-label="Response layout">
              <button aria-pressed={!stacked} onClick={() => layout(false)}>
                <Columns2 size={15} /> Side by side
              </button>
              <button aria-pressed={stacked} onClick={() => layout(true)}>
                <Rows2 size={15} /> Stacked
              </button>
            </div>
            </div>
          )}
        </div>
        <div
          className={'responses ' + (stacked ? 'stacked' : '')}
          style={{
            gridTemplateColumns: stacked ? '1fr' : 'repeat(' + Math.min(run.ids.length, 3) + ',minmax(0,1fr))',
          }}
        >
          {run.ids.map((id) => (
            <ResponseCard
              key={id}
              model={model(id)}
              row={run.rows[id]}
              single={single}
              stacked={stacked}
              open={!closed[id]}
              onToggle={() => setClosed({ ...closed, [id]: !closed[id] })}
              busy={busy}
              retry={retry}
            />
          ))}
        </div>
      </section>
      {!single && <ComparisonOverview run={run} name={name} busy={busy} retry={retry} sample={sample} />}
    </>
  )
}

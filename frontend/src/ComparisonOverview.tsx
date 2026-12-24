import { Award, Clock3, LoaderCircle, Sparkles } from 'lucide-react'
import type { Winners } from './api'
import type { Run } from './Results'
import { cost, duration } from './formatMetrics'

type ModelName = (id: string | null) => string

const metricRows = [
  ['responseTimeMs', 'Total time'],
  ['ttftMs', 'Time to first token'],
  ['estimatedCostUsd', 'Estimated cost'],
] as const

function MetricsTable({ run, winners, name }: { run: Run; winners: Winners; name: ModelName }) {
  const { rows } = run
  return (
    <div className="metrics surface">
      <h3>
        <Clock3 size={17} />
        Performance &amp; cost
      </h3>
      <div className="overflow-x-auto">
        <table>
          <thead>
            <tr>
              <th>Metric</th>
              {run.ids.map((id) => (
                <th key={id}>{name(id)}</th>
              ))}
              <th>Winner</th>
            </tr>
          </thead>
          <tbody>
            {metricRows.map(([key, label]) => (
              <tr key={key}>
                <th>{label}</th>
                {run.ids.map((id) => {
                  const x = rows[id].result?.metrics[key]
                  return (
                    <td
                      key={id}
                      data-model={name(id)}
                      className={winners[key].includes(id) ? 'winner' : ''}
                    >
                      {x == null ? '—' : key === 'estimatedCostUsd' ? cost(x) : duration(x)}
                    </td>
                  )
                })}
                <td data-model="Winner" className="winner">
                  {winners[key].length > 1
                    ? 'Tie'
                    : winners[key].length
                      ? name(winners[key][0])
                      : '—'}
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}

export default function ComparisonOverview({
  run, name, busy, retry, sample,
}: {
  run: Run
  name: ModelName
  busy: boolean
  retry: (id: string) => void
  sample: boolean
}) {
  const { rows, review, winners } = run
  const v = review?.verdict
  const complete = run.ids.filter((id) => rows[id].result)
  if (!winners) return null
  return (
    <section>
      <div className="section-title">
        <h2>Comparison overview</h2>
        {complete.length < run.ids.length && (
          <small>
            Partial results · {complete.length} of {run.ids.length} complete
          </small>
        )}
      </div>
      <MetricsTable run={run} winners={winners} name={name} />
      {run.evalState === 'PENDING' && (
        <div className="helper flex gap-2 items-center mt-4">
          <LoaderCircle size={16} className="animate-spin" />
          Evaluating responses with {name(run.judge)}…
        </div>
      )}
      {run.evalState === 'SKIPPED' && (
        <div className="helper mt-3">Evaluation requires at least two complete responses.</div>
      )}
      {run.error && (
        <div className="error mt-3">
          {run.error}{' '}
          <button className="link" disabled={busy || complete.length < 2} onClick={() => retry('judge')}>
            Retry evaluation
          </button>
        </div>
      )}
      {v && (
        <>
          <div className="surface review">
            <div className="flex justify-between items-center flex-wrap gap-2">
              <h3>
                <Sparkles size={18} />
                {sample ? 'Sample quality comparison' : 'AI-assisted quality comparison'}
              </h3>
              <small>
                {name(run.judge)}
                {review.usage ? ' · ' + cost(review.usage.estimatedCostUsd) + ' evaluation cost' : ''}
              </small>
            </div>
            {(
              [
                ['Similarities', v.similarities],
                ['Key differences', v.differences],
                ['Contradictions', v.contradictions],
              ] as const
            ).map(([label, items]) => (
              <div className="finding" key={label}>
                <b>{label}</b>
                <div>
                  {items.length ? items.map((x, i) => <p key={i}>{x}</p>) : 'None identified.'}
                </div>
              </div>
            ))}
            <details>
              <summary>Strengths and limitations</summary>
              {v.assessments.map((a) => (
                <div key={a.modelId} className="finding">
                  <b>{name(a.modelId)}</b>
                  <p>
                    {a.strength} {a.limitation}
                  </p>
                </div>
              ))}
            </details>
            <div className="quality">
              <Award size={18} />
              <b>Quality winner · {name(v.qualityWinner)}</b>
              <span>{v.qualityReason}</span>
            </div>
          </div>
          <div className="recommend">
            <h3>
              <Sparkles size={19} />
              {v.recommended
                ? 'Recommended for this prompt · ' + name(v.recommended)
                : 'No clear recommendation'}
            </h3>
            <p>{v.reason}</p>
            {v.alternatives.map((a, i) => (
              <p key={i}>
                <b>{name(a.modelId)}</b> · {a.reason}
              </p>
            ))}
          </div>
          <small className="mt-3">
            AI evaluations may contain inaccuracies.{' '}
            {sample
              ? 'All results shown here are scripted examples.'
              : 'Review the responses before choosing a model.'}
          </small>
        </>
      )}
    </section>
  )
}

import { useEffect, useRef, useState } from 'react'
import { Check, Search, X, RotateCcw, SlidersHorizontal } from 'lucide-react'
import type { Model, ParameterConstraints, Settings } from './api'

const PARAMETER_LABELS: Record<string, string> = {
  temperature: 'Temperature',
  topP: 'Top P',
  topK: 'Top K',
  reasoningEffort: 'Reasoning effort',
}

export function Mark({ m }: { m: Model }) {
  return (
    <span className={'mark ' + m.provider} aria-hidden="true">
      <span className="provider-initial">{m.provider.charAt(0)}</span>
    </span>
  )
}
export function Picker({
  models,
  chosen,
  onApply,
  close,
}: {
  models: Model[]
  chosen: string[]
  onApply: (ids: string[]) => void
  close: () => void
}) {
  const [draft, set] = useState(chosen)
  const [query, search] = useState('')
  const modal = useRef<HTMLDialogElement>(null)
  useEffect(() => {
    const d = modal.current!
    d.showModal()
    return () => d.close()
  }, [])
  const filtered = models.filter((m) =>
    (m.name + ' ' + m.provider).toLowerCase().includes(query.trim().toLowerCase()),
  )
  return (
    <dialog ref={modal} onCancel={close} aria-label="Select models">
      <div className="p-5 flex justify-between items-center">
        <h2>
          Select models <small>{draft.length} selected</small>
        </h2>
        <button aria-label="Close" onClick={close}>
          <X />
        </button>
      </div>
      <label className="search">
        <Search size={16} />
        <input
          type="search"
          placeholder="Search by model or provider"
          aria-label="Search models"
          value={query}
          onChange={(e) => search(e.target.value)}
        />
      </label>
      <div className="pick cap">
        <span>Model</span>
        <span>Capabilities</span>
        <span>Context</span>
        <span>Input / 1M</span>
        <span>Output / 1M</span>
      </div>
      {filtered.map((m) => {
        const on = draft.includes(m.id)
        return (
          <label className={'pick ' + (on ? 'picked' : '')} key={m.id}>
            <span className="flex items-center gap-2">
              <input
                aria-label={m.name}
                type="checkbox"
                checked={on}
                onChange={() => set(on ? draft.filter((x) => x !== m.id) : [...draft, m.id])}
              />
              <Mark m={m} />
              <span>
                <b>{m.name}</b>
                <small>{m.provider}</small>
              </span>
            </span>
            <span>
              {m.reference}
              <small>Max output: {m.maxOutputTokens.toLocaleString('en-US')} · {m.supportedParameters.map((p) => PARAMETER_LABELS[p] ?? p).join(', ')}</small>
            </span>
            <span>{(m.contextWindow / 1e6).toFixed(2)}M</span>
            <span>${m.inputUsdPerMillionTokens.toFixed(2)}</span>
            <span>${m.outputUsdPerMillionTokens.toFixed(2)}</span>
          </label>
        )
      })}
      {!filtered.length && <p className="p-6">No matching models</p>}
      <div className="helper">
        Select at least one model. Prices in
        USD per million tokens. Check current rates before live use.
      </div>
      <div className="flex justify-end gap-3 p-4">
        <button className="soft" onClick={close}>
          Cancel
        </button>
        <button className="primary" disabled={draft.length < 1} onClick={() => onApply(draft)}>
          <Check size={16} /> Confirm selection
        </button>
      </div>
    </dialog>
  )
}
// Edits apply as you type and take effect on the next Run. Only valid values are applied, so an
// invalid field never reaches the request. Cancel restores the values from when the panel opened.
export function Editor({
  m,
  initial,
  limits,
  onChange,
  onValidity,
  close,
}: {
  m: Model
  initial: Settings
  limits: ParameterConstraints
  onChange: (next: Settings) => void
  onValidity: (valid: boolean) => void
  close: () => void
}) {
  const [opened] = useState(initial)
  const [v, set] = useState(initial)
  const outputLimit = m.maxOutputTokens
  const problem = settingsProblem(v, m, limits)
  useEffect(() => onValidity(!problem), [problem, onValidity])
  function update(next: Settings) {
    set(next)
    if (!settingsProblem(next, m, limits)) onChange(next)
  }
  return (
    <form className="editor" onSubmit={(e) => e.preventDefault()}>
      <div className="flex justify-between items-center">
        <b className="flex gap-2 items-center">
          <SlidersHorizontal size={16} />
          {m.name} settings
        </b>
        <button type="button" aria-label="Close settings" onClick={close}>
          <X size={16} />
        </button>
      </div>
      <div className="params">
        <label>
          Max output tokens
          <input
            aria-label="Max output tokens"
            aria-describedby="model-output-limit"
            type="number"
            required
            min={limits.minOutputTokens}
            max={outputLimit}
            value={v.maxOutputTokens || ''}
            onChange={(e) => update({ ...v, maxOutputTokens: Number(e.target.value) })}
          />
          <small id="model-output-limit">
            Max {outputLimit.toLocaleString('en-US')} tokens
          </small>
        </label>
        {m.supportedParameters.includes('reasoningEffort') && (
          <label>
            Reasoning effort
            <select
              aria-label="Reasoning effort"
              value={v.reasoningEffort ?? ''}
              onChange={(e) => update({ ...v, reasoningEffort: e.target.value || undefined })}
            >
              <option value="">Model default</option>
              {m.reasoningEfforts.map((level) => (
                <option key={level} value={level}>
                  {level[0].toUpperCase() + level.slice(1)}
                </option>
              ))}
            </select>
          </label>
        )}
        {(['temperature', 'topP', 'topK'] as const)
          .filter((k) => m.supportedParameters.includes(k))
          .map((k) => (
            <label key={k}>
              {{ temperature: 'Temperature', topP: 'Top P', topK: 'Top K' }[k]}
              <input
                type="number"
                step={k === 'topK' ? 1 : 'any'}
                min={limits[k].min}
                max={limits[k].max}
                placeholder="Model default"
                value={v[k] ?? ''}
                onChange={(e) =>
                  update({ ...v, [k]: e.target.value === '' ? undefined : Number(e.target.value) })
                }
              />
            </label>
          ))}
      </div>
      {problem && <small role="alert">{problem}</small>}
      <div className="flex gap-3 items-center flex-wrap">
        <button type="button" className="link" onClick={() => update({ maxOutputTokens: limits.defaultMaxOutputTokens })}>
          <RotateCcw size={14} />
          Reset defaults
        </button>
        <small className="mr-auto">Changes apply when you click Run.</small>
        <button
          type="button"
          className="soft"
          onClick={() => {
            onChange(opened)
            close()
          }}
        >
          Cancel
        </button>
      </div>
    </form>
  )
}

// The first reason these settings cannot be sent, or an empty string when they are valid.
function settingsProblem(v: Settings, m: Model, limits: ParameterConstraints) {
  const tokens = v.maxOutputTokens
  if (!Number.isInteger(tokens) || tokens < limits.minOutputTokens || tokens > m.maxOutputTokens) {
    return 'Max output tokens must be a whole number from ' + limits.minOutputTokens.toLocaleString('en-US') +
      ' to ' + m.maxOutputTokens.toLocaleString('en-US') + '.'
  }
  if (m.exclusiveSampling && v.temperature != null && v.topP != null) {
    return 'Choose either temperature or Top P.'
  }
  const names = { temperature: 'Temperature', topP: 'Top P', topK: 'Top K' }
  for (const k of ['temperature', 'topP', 'topK'] as const) {
    const value = v[k]
    if (value == null) continue
    const range = limits[k]
    const tooLow = range.exclusiveMin ? value <= range.min : value < range.min
    if (Number.isNaN(value) || tooLow || value > range.max || (k === 'topK' && !Number.isInteger(value))) {
      return names[k] + ' must be ' + (range.exclusiveMin ? 'greater than ' : 'from ') + range.min + ' to ' + range.max + '.'
    }
  }
  return ''
}

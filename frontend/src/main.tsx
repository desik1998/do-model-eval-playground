import { useEffect, useState } from 'react'
import { createRoot } from 'react-dom/client'
import {
  ChevronRight,
  Plus,
  SlidersHorizontal,
  X,
  Play,
  LoaderCircle,
  Sparkles,
  Layers3,
} from 'lucide-react'
import { useComparison } from './useComparison'
import type { PlaygroundResponse, Settings } from './api'
import { Editor, Mark, Picker } from './Models'
import Results from './Results'
import '@fontsource-variable/inter'
import './style.css'

const defaultPrompt = 'Explain eventual consistency using a shopping cart in under 60 words. Include one way to avoid a stale read.'
const defaultModelIds = ['deepseek-v4.1-flash-1214', 'qwen3.8-max']
const evaluatorId = 'kimi-k3.1-pro'

function Playground({ config }: { config: PlaygroundResponse }) {
  const { models } = config
  const defaults: Settings = { maxOutputTokens: config.parameterConstraints.defaultMaxOutputTokens }
  const [ids, choose] = useState(defaultModelIds)
  const [params, configure] = useState<Record<string, Settings>>({})
  const [prompt, write] = useState(defaultPrompt)
  const [picker, showPicker] = useState(false)
  const [editor, edit] = useState('')
  const [evaluate, enable] = useState(true)
  const [stacked, stack] = useState(false)
  const model = (id: string) => models.find((m) => m.id === id)!
  const settings = (id: string) => params[id] ?? defaults
  const { busy, error, run, missing, stale, clearError, execute } = useComparison({
    prompt, ids, settings, evaluate, evaluatorId,
    // Same rule as the backend's longer first-token wait for reasoning requests.
    thinks: (id) => model(id).reasoning || !!settings(id).reasoningEffort,
  })
  const canEvaluate = ids.length > 1
  // An open settings panel with an invalid field blocks Run. Valid edits are already applied.
  const [settingsValid, setSettingsValid] = useState(true)
  const valid = !!prompt.trim() && ids.length > 0 && settingsValid
  // Edits keep the last results visible. Run replaces them, and cached answers are keyed by
  // prompt and settings, so only unchanged models are reused.
  function changed() {
    clearError()
    closeEditor()
  }
  function closeEditor() {
    edit('')
    setSettingsValid(true)
  }
  function changePrompt(p: string) {
    write(p)
    changed()
  }
  return (
    <>
      <header>
        <div className="shell flex items-center gap-3">
          <div className="brand">
            <svg viewBox="0 0 32 32" fill="currentColor" width="28" height="28" aria-hidden="true">
              <path d="M16 31v-6a9 9 0 1 0-9-9H1A15 15 0 1 1 16 31Z" />
              <path d="M10 19h6v6h-6zM6 25h4v4H6zM3 22h3v3H3z" />
            </svg>
            DigitalOcean
          </div>
          <ChevronRight size={15} className="crumb" />
          <span className="crumb">Playground</span>
        </div>
      </header>
      <main className="shell">
        <div className="title">
          <h1>Model Eval Playground</h1>
          <p>Compare answers, speed and cost for a single prompt.</p>
        </div>
        <fieldset disabled={busy} className="surface composer">
          <div className="section-title">
            <label htmlFor="prompt">Prompt</label>
            {prompt !== defaultPrompt && (
              <button className="link" onClick={() => changePrompt(defaultPrompt)}>
                Restore default
              </button>
            )}
          </div>
          <textarea
            id="prompt"
            placeholder="Enter a prompt for all models"
            value={prompt}
            onChange={(e) => changePrompt(e.target.value)}
          />
          <div className="flex flex-wrap gap-2 items-center mt-3">
            {ids.map((id) => (
              <div className={'chip ' + (editor === id ? 'active' : '')} key={id}>
                <Mark m={model(id)} />
                {model(id).name}
                <button
                  aria-label={'Settings for ' + model(id).name}
                  aria-expanded={editor === id}
                  onClick={() => (editor === id ? closeEditor() : edit(id))}
                >
                  <SlidersHorizontal size={15} />
                  <span>Settings</span>
                  {JSON.stringify(settings(id)) !== JSON.stringify(defaults) && (
                    <i aria-label="Modified" />
                  )}
                </button>
                <button
                  aria-label={'Remove ' + model(id).name}
                  onClick={() => {
                    changed()
                    choose(ids.filter((x) => x !== id))
                  }}
                >
                  <X size={15} />
                </button>
              </div>
            ))}
            <button
              className="add"
              onClick={() => {
                closeEditor()
                showPicker(true)
              }}
            >
              <Plus size={15} />
              {ids.length < models.length ? 'Add model' : 'Edit models'}
            </button>
          </div>
          {ids.length === 0 && <small className="mt-2">Select at least one model.</small>}
          {picker && (
            <Picker
              models={models}
              chosen={ids}
              onApply={(list) => {
                changed()
                choose(list)
                showPicker(false)
              }}
              close={() => showPicker(false)}
            />
          )}
          {editor && (
            <Editor
              key={editor}
              m={model(editor)}
              limits={config.parameterConstraints}
              initial={settings(editor)}
              close={closeEditor}
              onChange={(s) => {
                configure((current) => ({ ...current, [editor]: s }))
                clearError()
              }}
              onValidity={setSettingsValid}
            />
          )}
          <div className="runbar">
            <div>
              {canEvaluate && (
                <>
                  <div className="flex items-center flex-wrap gap-3">
                    <label className="flex items-center gap-2">
                      <input
                        type="checkbox"
                        role="switch"
                        checked={evaluate}
                        onChange={(e) => {
                          enable(e.target.checked)
                          changed()
                        }}
                      />
                      AI evaluation
                    </label>
                    {evaluate && <span>{model(evaluatorId).name}</span>}
                  </div>
                  {evaluate && (
                    <small className="mt-1.5">
                      {ids.includes(evaluatorId)
                        ? 'This model will judge its own response. Results may be biased.'
                        : 'Includes one additional inference request.'}
                    </small>
                  )}
                </>
              )}
            </div>
            <div className="flex flex-wrap gap-3 items-center">
              <button disabled={!valid} className="primary" onClick={() => execute()}>
                {busy ? (
                  <LoaderCircle size={16} className="animate-spin" />
                ) : (
                  <Play size={14} fill="currentColor" />
                )}
                {busy
                  ? 'Running…'
                  : missing === 0 && canEvaluate && evaluate
                    ? 'Re-evaluate'
                    : missing === 0
                      ? 'Show results'
                      : 'Run'}
              </button>
            </div>
          </div>
          {missing < ids.length && !busy && (
            <div className="reuse">
              <button className="link" disabled={!valid} onClick={() => execute('all')}>
                Run all again
              </button>
            </div>
          )}
        </fieldset>
        {error && (
          <p className="error mt-3" role="alert">
            {error}
          </p>
        )}
        {stale && !busy && (
          <small className="stale" role="status">
            These results are from before your changes. Click Run to update them.
          </small>
        )}
        {run ? (
          <Results
            run={run}
            models={models}
            busy={busy}
            stacked={stacked}
            layout={stack}
            retry={(id) => { if (!editor) void execute(id) }}
            sample={run.scripted === true}
          />
        ) : (
          <div className="empty">
            <Layers3 size={30} />
            <h2>Ready to run</h2>
            <p>Click Run to see the responses.</p>
          </div>
        )}
        {run?.scripted !== true && (
          <footer>
            <Sparkles size={15} />
            Prices are estimates using standard text token rates.
          </footer>
        )}
      </main>
    </>
  )
}
function App() {
  const [config, setConfig] = useState<PlaygroundResponse>()
  const [failed, setFailed] = useState(false)

  async function loadPlayground() {
    setFailed(false)
    try {
      const response = await fetch('/api/v1/playground')
      if (!response.ok) throw new Error('Playground unavailable')
      const data: PlaygroundResponse = await response.json()
      const ids = new Set(data.models.map((model) => model.id))
      if (
        !defaultModelIds.every((id) => ids.has(id)) ||
        !ids.has(evaluatorId) ||
        !data.parameterConstraints
      ) {
        throw new Error('Invalid playground defaults')
      }
      setConfig(data)
    } catch {
      setFailed(true)
    }
  }

  useEffect(() => {
    void loadPlayground()
  }, [])

  if (failed)
    return (
      <main className="shell py-10">
        <p role="alert">Could not load the playground.</p>
        <button className="primary mt-3" onClick={loadPlayground}>Retry</button>
      </main>
    )
  if (!config) return <main className="shell py-10" role="status">Loading models…</main>
  return <Playground config={config} />
}
createRoot(document.getElementById('root')!).render(<App />)

import { memo, useEffect, useRef, useState } from 'react'
import type { ComponentPropsWithoutRef } from 'react'
import Markdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import highlight from 'rehype-highlight'
import { Check, ChevronDown, ChevronRight, ChevronUp, Copy, LoaderCircle, RotateCw, TriangleAlert } from 'lucide-react'
import { Mark } from './Models'
import type { Model } from './api'
import type { Row } from './Results'
import { cost, duration } from './formatMetrics'

function CopyButton({ label, text }: { label: string; text: () => string }) {
  const [status, setStatus] = useState('')
  async function copy() {
    try {
      await navigator.clipboard.writeText(text())
      setStatus('Copied')
    } catch {
      setStatus('Copy failed')
    }
  }
  return (
    <button className="link" type="button" aria-label={label} onClick={copy}>
      <Copy size={14} />
      <span aria-live="polite">{status || label}</span>
    </button>
  )
}

function CodeBlock({ children, ...props }: ComponentPropsWithoutRef<'pre'>) {
  const ref = useRef<HTMLPreElement>(null)
  return (
    <div className="code-block">
      <CopyButton label="Copy code" text={() => ref.current?.textContent ?? ''} />
      <pre {...props} ref={ref}>{children}</pre>
    </div>
  )
}

const ResponseText = memo(function ResponseText({ text }: { text: string }) {
  return (
    <Markdown
      remarkPlugins={[remarkGfm]}
      rehypePlugins={[highlight]}
      components={{
        img: ({ alt }) => <span>{alt}</span>,
        a: ({ children }) => <span>{children}</span>,
        pre: ({ node: _node, ...props }) => <CodeBlock {...props} />,
      }}
    >
      {text}
    </Markdown>
  )
})

// In the stacked layout long answers start as a preview so readers can scan every model first.
const PREVIEW_HEIGHT_PX = 220

// Compares against the preview height, not the current box, so the toggle stays correct while
// an expanded answer keeps streaming.
function useOverflow(enabled: boolean) {
  const content = useRef<HTMLDivElement>(null)
  const [overflows, setOverflows] = useState(false)
  useEffect(() => {
    const element = content.current
    if (!enabled || !element) {
      setOverflows(false)
      return
    }
    const measure = () => setOverflows(element.offsetHeight > PREVIEW_HEIGHT_PX)
    measure()
    const observer = new ResizeObserver(measure)
    observer.observe(element)
    return () => observer.disconnect()
  }, [enabled])
  return { content, overflows }
}

// Seconds since the card started waiting, while the model reasons before its first token.
function useThinkingSeconds(active: boolean) {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    if (!active) return
    const started = Date.now()
    setSeconds(0)
    const timer = setInterval(() => setSeconds(Math.floor((Date.now() - started) / 1000)), 1000)
    return () => clearInterval(timer)
  }, [active])
  return seconds
}

// A one-line plain-text preview for collapsed cards.
function preview(text: string) {
  return text.replace(/```[\s\S]*?```/g, ' [code] ').replace(/[#>*_`|~-]+/g, ' ').replace(/\s+/g, ' ').trim()
}

export default function ResponseCard({
  model, row, single, stacked, open, onToggle, busy, retry,
}: {
  model: Model
  row: Row
  single: boolean
  stacked: boolean
  open: boolean
  onToggle: () => void
  busy: boolean
  retry: (id: string) => void
}) {
  const metrics = row.result?.metrics
  const failed = row.state === 'Failed'
  const [expanded, setExpanded] = useState(false)
  const collapsible = stacked && !single
  const showBody = !collapsible || open
  const { content, overflows } = useOverflow(collapsible && open)
  const collapsed = collapsible && !expanded
  const bodyId = 'response-' + model.id
  const thinking = row.state === 'Waiting' && !!row.thinks
  const thinkingSeconds = useThinkingSeconds(thinking)
  const status = (
    <span className={'status ' + (failed ? 'failed' : metrics ? 'ok' : '')} role="status">
      {failed ? <TriangleAlert size={13} /> : metrics ? <Check size={14} /> : (
        <LoaderCircle size={13} className="animate-spin" />
      )}
      {thinking ? 'Thinking… ' + thinkingSeconds + ' s' : row.state}
    </span>
  )
  return (
    <article className={'reply surface' + (collapsible && !open ? ' closed' : '')}>
      {collapsible ? (
        <button
          type="button"
          className="reply-head card-toggle"
          aria-expanded={open}
          aria-controls={bodyId}
          aria-label={(open ? 'Collapse ' : 'Expand ') + model.name}
          onClick={onToggle}
        >
          <ChevronRight size={16} className={'chevron' + (open ? ' open' : '')} aria-hidden="true" />
          <Mark m={model} />
          <b className="shrink-0">{model.name}</b>
          <span className="summary" aria-hidden="true">
            {!open && (row.error ?? preview(row.text))}
          </span>
          {!open && metrics && (
            <span className="summary-metrics" aria-hidden="true">
              {duration(metrics.responseTimeMs)} · {cost(metrics.estimatedCostUsd)}
            </span>
          )}
          {status}
        </button>
      ) : (
        <div className="reply-head">
          <b className="inline-flex items-center gap-2">
            <Mark m={model} />{model.name}
          </b>
          {status}
        </div>
      )}
      {showBody && <div
        id={bodyId}
        className={'copy' + (collapsed && overflows ? ' faded' : '')}
        style={collapsed ? { maxHeight: PREVIEW_HEIGHT_PX, overflow: 'hidden' } : undefined}
      >
        <div ref={content}>
          {thinking && (
            <p className="thinking">Reasoning before answering. The answer streams once the model starts writing.</p>
          )}
          <ResponseText text={row.text} />
          {row.state === 'Streaming' && <span className="caret" />}
          {row.error && <p className="error">{row.error}</p>}
        </div>
      </div>}
      {showBody && collapsible && overflows && (
        <button
          type="button"
          className="link expand"
          aria-expanded={expanded}
          aria-controls={bodyId}
          onClick={() => setExpanded(!expanded)}
        >
          {expanded ? <ChevronUp size={15} /> : <ChevronDown size={15} />}
          {expanded ? 'Show less' : 'Show more'}
        </button>
      )}
      {single && metrics && (
        <div className="helper">
          Total time {duration(metrics.responseTimeMs)} · TTFT {duration(metrics.ttftMs)} · Estimated cost {cost(metrics.estimatedCostUsd)}
        </div>
      )}
      {showBody && <div className="reply-foot">
        <span>
          {metrics ? (metrics.outputTokens ?? '—') + ' output tokens' : failed ? 'Incomplete' : thinking ? 'Thinking…' : 'Generating…'}
        </span>
        <div className="flex items-center flex-wrap gap-2">
          {!!row.text && <CopyButton label="Copy response" text={() => row.text} />}
          <button className="link" aria-label={'Retry ' + model.name} disabled={busy} onClick={() => retry(model.id)}>
            <RotateCw size={14} /> Retry
          </button>
        </div>
      </div>}
    </article>
  )
}

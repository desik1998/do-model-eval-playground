import { test, expect } from '@playwright/test'
import type { Page } from '@playwright/test'
import { createParser } from 'eventsource-parser'
import type { Model, Result, Review } from '../src/api'

// Separate opt-in suite. Use only a private server with live inference enabled.
test.skip(process.env.LIVE_E2E !== '1' || !process.env.E2E_URL, 'Requires explicit paid live E2E opt-in')
test.setTimeout(285_000)

const judge = 'kimi-k3.1-pro'

declare global {
  interface Window {
    comparisonStream: Promise<string>
  }
}

// Chromium may discard a finished SSE body before Playwright can read it.
// Tee the real response in the browser, without stubbing the network or changing app code.
test.beforeEach(async ({ page }) => {
  await page.addInitScript(() => {
    const fetch = window.fetch.bind(window)
    window.fetch = async (url, init) => {
      const response = await fetch(url, init)
      if (url === '/api/v1/comparisons') {
        window.comparisonStream = response.clone().text()
      }
      return response
    }
  })
})

async function run(page: Page, button: string, count: number, reused = 0) {
  await page.evaluate(() => { Reflect.deleteProperty(window, "comparisonStream") })
  const pending = page.waitForResponse((r) => r.url().endsWith('/api/v1/comparisons'))
  await page.getByRole('button', { name: button, exact: true }).click()
  const response = await pending
  expect(response.status()).toBe(200)
  expect(response.headers()['content-type']).toContain('text/event-stream')
  const events: string[] = []
  const deltas = new Set<string>()
  const results: Result[] = []
  const failures: string[] = []
  let review: Review | undefined
  let evaluator = ''
  let scripted = true
  const parser = createParser({
    onEvent({ event, data }) {
      if (!event) return
      events.push(event)
      const item = JSON.parse(data)
      if (event === 'comparison.started') scripted = item.scripted
      if (event === 'model.delta' && item.content.trim()) deltas.add(item.modelId)
      if (event === 'model.completed' || event === 'model.reused') results.push(item)
      if (event === 'evaluation.started') evaluator = item.modelId
      if (event === 'evaluation.completed') review = item
      if (event.endsWith('.failed')) failures.push((item.modelId ?? 'evaluation') + ': ' + item.code)
      if (event === 'comparison.completed') console.log('Summary', item.status, item.evaluationStatus)
    },
  })
  await page.waitForFunction(() => !!window.comparisonStream)
  parser.feed(await page.evaluate(() => window.comparisonStream))
  console.log('Completed', results.map((r) => [r.modelId, r.metrics.ttftMs, r.metrics.outputTokens, r.metrics.estimatedCostUsd]))
  console.log('Judge', evaluator, review?.usage?.estimatedCostUsd, 'Failures', failures)
  expect(scripted).toBe(false)
  expect(events.at(-1)).toBe('comparison.completed')
  expect(failures).toEqual([])
  expect(results).toHaveLength(count)
  expect(deltas.size).toBe(count - reused)
  expect(events.filter((e) => e === 'model.reused')).toHaveLength(reused)
  for (const result of results) {
    expect(result.response.trim()).toBeTruthy()
    expect(result.metrics.outputTokens).toBeGreaterThan(0)
    expect(result.metrics.estimatedCostUsd).toBeGreaterThan(0)
  }
  await expect(page.locator('.reply')).toHaveCount(count)
  if (count === 1) {
    expect(evaluator).toBe('')
    await expect(page.getByRole('table')).toHaveCount(0)
    return
  }
  expect(evaluator).toBe(judge)
  expect(review?.verdict.assessments.map((a) => a.modelId).sort()).toEqual(results.map((r) => r.modelId).sort())
  await expect(page.locator('.review')).toContainText('Kimi K3.1 Pro')
  await expect(page.locator('.recommend')).toBeVisible()
  await expect(page.getByRole('table')).toBeVisible()
}

test('six parallel candidates stream and receive a Kimi verdict', async ({ page }) => {
  await page.goto('/')
  const config = await (await page.request.get('/api/v1/playground')).json()
  expect(config.models).toHaveLength(7)
  await page.getByLabel('Prompt', { exact: true }).fill('Explain a stale read in one sentence using a shopping cart. Give one remedy in under 35 words.')
  await page.getByRole('button', { name: 'Add model', exact: true }).click()
  for (const m of config.models as Model[]) {
    if (m.id !== judge) await page.getByRole('checkbox', { name: m.name, exact: true }).check()
  }
  await page.getByRole('button', { name: 'Confirm selection' }).click()
  await run(page, 'Run', 6)
})

test('Kimi can also stream alone without a judge call', async ({ page }) => {
  await page.goto('/')
  await page.getByRole('button', { name: 'Add model', exact: true }).click()
  for (const candidate of await page.getByRole('checkbox').all()) {
    await candidate.setChecked((await candidate.getAttribute('aria-label')) === 'Kimi K3.1 Pro')
  }
  await page.getByRole('button', { name: 'Confirm selection' }).click()
  await page.getByLabel('Prompt', { exact: true }).fill('Reply with the word OK.')
  await run(page, 'Run', 1)
})

test('default pair, re-evaluation, and individual retry reuse completed answers', async ({ page }) => {
  await page.goto('/')
  await run(page, 'Run', 2)
  await run(page, 'Re-evaluate', 2, 2)
  await run(page, 'Retry Qwen3.8 Max', 2, 1)
})

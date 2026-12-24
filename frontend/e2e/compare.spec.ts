import { createParser } from 'eventsource-parser'
import { test, expect } from '@playwright/test'

test.beforeEach(async ({ page }) => {
  await page.goto('/')
  await expect(page.getByRole('banner')).toHaveText('DigitalOceanPlayground')
  await expect(page.getByText(/Sample mode|Offline demo/i)).toHaveCount(0)
})

test('add a model, stream, change layout and only regenerate edited models', async ({ page }) => {
  const button = (name: string) => page.getByRole('button', { name, exact: true })
  await button('Add model').click()
  await page.getByRole('searchbox').fill('Kimi')
  await page.getByRole('checkbox', { name: 'Kimi K3.1 Pro' }).check()
  await button('Confirm selection').click()
  await button('Run').click()
  await expect(page.getByText('Streaming', { exact: true }).first()).toBeVisible()
  await expect(page.getByText('Scripted responses · No inference charges')).toBeVisible()
  await expect(page.locator('.recommend')).toContainText('Qwen3.8 Max')
  await expect(page.locator('.quality')).toContainText('Kimi K3.1 Pro')
  await expect(page.locator('.reply')).toHaveCount(3)
  await button('Stacked').click()
  await expect(page.locator('.responses')).toHaveClass(/stacked/)
  await button('Side by side').click()
  await button('Settings for Qwen3.8 Max').click()
  await page.getByLabel('Max output tokens').fill('2048')
  // Edits apply as you type and keep the previous results until the next run.
  await expect(page.getByText('Changes apply when you click Run.')).toBeVisible()
  await expect(page.locator('.reply')).toHaveCount(3)
  await expect(page.getByText(/These results are from before your changes/)).toBeVisible()
  await button('Run').click()
  await expect(page.getByText(/These results are from before your changes/)).toHaveCount(0)
  await expect(page.locator('.recommend')).toBeVisible()
  await expect(page.getByText('Existing', { exact: true })).toHaveCount(2)
  await button('Re-evaluate').click()
  await expect(page.locator('.recommend')).toBeVisible()
  await expect(page.getByText('Existing', { exact: true })).toHaveCount(3)
})
test('isolates failure and retries only the timed out candidate', async ({ page }) => {
  // Keep a completed result so the retry exercises reuse.
  await page.route('**/api/v1/comparisons', async (route) => {
    const response = await route.fetch()
    const [first, second] = route.request().postDataJSON().models
    const events: string[] = []
    const emit = (event: string, data: unknown) =>
      events.push('event: ' + event + '\ndata: ' + JSON.stringify(data) + '\n\n')
    const parser = createParser({
      onEvent({ event, data }) {
        const result = JSON.parse(data)
        if (event === 'model.completed') {
          expect(result.metrics).not.toHaveProperty('inputTokens')
          expect(result.metrics).toHaveProperty('estimatedCostUsd')
        }
        if (event === 'comparison.started' || (event === 'model.completed' && result.modelId === first.modelId)) emit(event, result)
      },
    })
    parser.feed(await response.text())
    emit('model.failed', { modelId: second.modelId, message: 'Model timed out.' })
    emit('metrics.completed', { responseTimeMs: [], ttftMs: [], estimatedCostUsd: [] })
    emit('comparison.completed', { status: 'PARTIAL', evaluationStatus: 'SKIPPED' })
    await route.fulfill({ contentType: 'text/event-stream', body: events.join('') })
  }, { times: 1 })
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.getByText(/Evaluation requires at least two/)).toBeVisible()
  await page.getByRole('button', { name: 'Retry Qwen3.8 Max' }).click()
  await expect(page.locator('.recommend')).toBeVisible()
  await expect(page.getByText('Existing', { exact: true })).toHaveCount(1)
})
test('long prompts stay runnable and the server checks context limits', async ({ page }) => {
  await page.getByLabel('Prompt', { exact: true }).fill('東京 🌍 '.repeat(1000))
  await expect(page.getByRole('button', { name: 'Run', exact: true })).toBeEnabled()
  await expect(page.getByText(/remaining context/)).toHaveCount(0)
})

test('phone, code blocks, prompt validation and opt-out', async ({ page }) => {
  await page.setViewportSize({ width: 375, height: 812 })
  const prompt = page.getByLabel('Prompt', { exact: true })
  await expect(prompt).toHaveValue(/shopping cart/)
  await expect(
    page.getByRole('button', { name: /Shopping cart|Customer support|Python|^Compare$/ }),
  ).toHaveCount(0)
  await prompt.fill('x'.repeat(4100))
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('Custom prompts require live mode')
  await page.getByRole('button', { name: 'Restore default' }).click()
  await expect(prompt).toHaveValue(/shopping cart/)
  const config = await (await page.request.get('/api/v1/playground')).json()
  expect(config).not.toHaveProperty('mode')
  expect(config).not.toHaveProperty('supportedPrompts')
  expect(config).not.toHaveProperty('defaultPrompt')
  await prompt.fill('Write a Python function that removes duplicates from a list while preserving order. Explain its time complexity.')
  await page.getByRole('switch').uncheck()
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.getByRole('table')).toBeVisible()
  await expect(page.locator('pre code.hljs')).toHaveCount(2)
  await page.context().grantPermissions(['clipboard-read', 'clipboard-write'])
  await page.getByRole('button', { name: 'Copy code', exact: true }).first().click()
  await expect(page.getByText('Copied', { exact: true }).first()).toBeVisible()
  expect(await page.evaluate(() => navigator.clipboard.readText())).toContain('def ')
  await page.getByRole('button', { name: 'Copy response', exact: true }).first().click()
  await expect.poll(() => page.evaluate(() => navigator.clipboard.readText())).toContain('~~~python')
  await expect(page.locator('.review')).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth)).toBeTruthy()
})

test('retry loads a reordered catalog and uses explicit defaults and limits', async ({ page }) => {
  const config = await (await page.request.get('/api/v1/playground')).json()
  const ids = ['deepseek-v4.1-flash-1214', 'qwen3.8-max', 'kimi-k3.1-pro']
  config.models = config.models.filter((model: { id: string }) => ids.includes(model.id)).reverse()
  config.models.find((m: { id: string }) => m.id === ids[1]).maxOutputTokens = 1500
  let attempts = 0
  await page.route('**/api/v1/playground', (route) =>
    ++attempts === 1 ? route.fulfill({ status: 503 }) : route.fulfill({ json: config }),
  )
  await page.reload()
  await expect(page.getByRole('alert')).toContainText('Could not load')
  await page.getByRole('button', { name: 'Retry' }).click()
  await expect(page.locator('.runbar')).toContainText('Kimi K3.1 Pro')
  await expect(page.getByRole('button', { name: 'Settings for DeepSeek V4.1 Flash 1214' })).toBeVisible()
  await page.getByRole('button', { name: 'Settings for Qwen3.8 Max' }).click()
  await expect(page.getByLabel('Max output tokens')).toHaveAttribute('max', '1500')
  expect(attempts).toBe(2)
})

test('selects more than three models', async ({ page }) => {
  await page.getByRole('button', { name: 'Add model', exact: true }).click()
  await page.getByRole('checkbox', { name: 'GLM-5.3' }).check()
  await page.getByRole('checkbox', { name: 'Kimi K3.1 Pro' }).check()
  await page.getByRole('button', { name: 'Confirm selection' }).click()
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.locator('.reply')).toHaveCount(4)
  await expect(page.getByRole('table')).toBeVisible()
  await expect(page.locator('.reply').filter({ hasText: 'Complete' })).toHaveCount(4)
})

test('runs one model without comparison or evaluation', async ({ page }) => {
  await page.getByRole('button', { name: 'Remove Qwen3.8 Max' }).click()
  await expect(page.getByRole('switch')).toHaveCount(0)
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.locator('.reply')).toHaveCount(1)
  await expect(page.locator('.reply')).toContainText('Complete')
  await expect(page.locator('.reply')).toContainText('Estimated cost')
  await expect(page.getByRole('table')).toHaveCount(0)
  await expect(page.getByText('Comparison overview')).toHaveCount(0)
  await expect(page.locator('.review')).toHaveCount(0)
})

test('retrying a failed evaluation sends only completed responses', async ({ page }) => {
  await page.getByRole('button', { name: 'Add model', exact: true }).click()
  await page.getByRole('checkbox', { name: 'GLM-5.3' }).check()
  await page.getByRole('button', { name: 'Confirm selection' }).click()
  let requests = 0
  await page.route('**/api/v1/comparisons', async (route) => {
    const choices = route.request().postDataJSON().models
    if (++requests === 2) {
      expect(choices).toHaveLength(2)
      expect(choices.every((choice: { previousResult?: unknown }) => choice.previousResult)).toBe(true)
      await route.continue()
      return
    }
    const response = await route.fetch()
    const failedId = choices[2].modelId
    const events: string[] = []
    const emit = (event: string, data: unknown) =>
      events.push('event: ' + event + '\ndata: ' + JSON.stringify(data) + '\n\n')
    const parser = createParser({
      onEvent({ event, data }) {
        const result = JSON.parse(data)
        if (event === 'comparison.started' ||
            (event === 'model.completed' && result.modelId !== failedId)) emit(event, result)
      },
    })
    parser.feed(await response.text())
    emit('model.failed', { modelId: failedId, message: 'Model timed out.' })
    emit('metrics.completed', { responseTimeMs: [], ttftMs: [], estimatedCostUsd: [] })
    emit('evaluation.started', { modelId: 'kimi-k3.1-pro' })
    emit('evaluation.failed', { message: 'Evaluation failed.' })
    emit('comparison.completed', { status: 'PARTIAL_SUCCESS', evaluationStatus: 'FAILED' })
    await route.fulfill({ contentType: 'text/event-stream', body: events.join('') })
  })
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await page.getByRole('button', { name: 'Retry evaluation' }).click()
  await expect(page.locator('.recommend')).toBeVisible()
  await expect(page.getByText('Existing', { exact: true })).toHaveCount(2)
  await expect(page.locator('.reply').filter({ hasText: 'GLM-5.3' })).toContainText('Model timed out.')
  expect(requests).toBe(2)
})

test('interrupted stream preserves a completed evaluation', async ({ page }) => {
  await page.route('**/api/v1/comparisons', async (route) => {
    const response = await route.fetch()
    const events: string[] = []
    const parser = createParser({
      onEvent({ event, data }) {
        if (event !== 'comparison.completed') {
          events.push('event: ' + event + '\ndata: ' + data + '\n\n')
        }
      },
    })
    parser.feed(await response.text())
    await route.fulfill({ contentType: 'text/event-stream', body: events.join('') })
  })
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.getByRole('alert')).toContainText('Connection interrupted')
  await expect(page.locator('.recommend')).toBeVisible()
  await expect(page.getByText(/Evaluating responses with/)).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Retry evaluation' })).toHaveCount(0)
  await expect(page.getByText('Complete', { exact: true })).toHaveCount(2)
})

test('terminal SSE event finishes the run even if the response stays open', async ({ page }) => {
  await page.evaluate(() => {
    const originalFetch = window.fetch
    window.fetch = (input, init) => {
      if (input !== '/api/v1/comparisons') return originalFetch(input, init)
      const body = JSON.parse(String(init?.body))
      const encoder = new TextEncoder()
      const stream = new ReadableStream({
        start(controller) {
          const emit = (event: string, data: unknown) =>
            controller.enqueue(encoder.encode('event: ' + event + '\ndata: ' + JSON.stringify(data) + '\n\n'))
          emit('comparison.started', { comparisonId: 'test', scripted: true })
          const modelId = body.models[0].modelId
          emit('model.completed', {
            modelId, response: 'Completed response.',
            metrics: { ttftMs: 100, responseTimeMs: 200, outputTokens: 3, estimatedCostUsd: 0.001 },
          })
          emit('comparison.completed', { status: 'SUCCESS', evaluationStatus: 'DISABLED' })
        },
        cancel() {
          document.body.dataset.streamCancelled = 'true'
        },
      })
      return Promise.resolve(new Response(stream, { headers: { 'Content-Type': 'text/event-stream' } }))
    }
  })
  await page.getByRole('button', { name: 'Remove Qwen3.8 Max' }).click()
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.getByRole('button', { name: 'Show results', exact: true })).toBeEnabled()
  await expect(page.locator('body')).toHaveAttribute('data-stream-cancelled', 'true')
  await expect(page.getByText('Completed response.')).toBeVisible()
})

test('caps output at 16,384 tokens or a lower provider limit', async ({ page }) => {
  const output = page.getByLabel('Max output tokens', { exact: true })
  await page.getByRole('button', { name: 'Settings for DeepSeek V4.1 Flash 1214' }).click()
  await expect(page.locator('#model-output-limit')).toHaveText('Max 16,384 tokens')
  await expect(output).toHaveAttribute('max', '16384')
  await output.fill('16385')
  await expect(page.getByRole('alert')).toHaveText('Max output tokens must be a whole number from 1 to 16,384.')
  await expect(page.getByRole('button', { name: 'Run', exact: true })).toBeDisabled()
  await output.fill('8192')
  await expect(page.getByRole('alert')).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Run', exact: true })).toBeEnabled()
  await page.getByRole('button', { name: 'Settings for Qwen3.8 Max' }).click()
  await expect(page.locator('#model-output-limit')).toHaveText('Max 16,384 tokens')
  await expect(output).toHaveAttribute('max', '16384')
  await page.getByRole('button', { name: 'Close settings' }).click()
  await page.getByRole('button', { name: 'Add model', exact: true }).click()
  await page.getByRole('checkbox', { name: 'GPT-OSS 120B' }).check()
  await page.getByRole('button', { name: 'Confirm selection' }).click()
  await page.getByRole('button', { name: 'Settings for GPT-OSS 120B' }).click()
  await expect(output).toHaveAttribute('max', '4096')
  await expect(page.locator('#model-output-limit')).toHaveText('Max 4,096 tokens')
  await output.fill('4097')
  await expect(page.getByRole('button', { name: 'Run', exact: true })).toBeDisabled()
  await output.fill('4096')
  await expect(page.getByRole('button', { name: 'Run', exact: true })).toBeEnabled()
  await page.getByRole('button', { name: 'Close settings' }).click()
  await expect(output).toHaveCount(0)
})

test('settings apply as you type and Cancel restores them', async ({ page }) => {
  const output = page.getByLabel('Max output tokens', { exact: true })
  const settings = page.getByRole('button', { name: 'Settings for Qwen3.8 Max' })
  await settings.click()
  await output.fill('2048')
  await page.getByRole('button', { name: 'Close settings' }).click()
  await settings.click()
  await expect(output).toHaveValue('2048')
  await output.fill('1024')
  await page.getByRole('button', { name: 'Cancel' }).click()
  await settings.click()
  await expect(output).toHaveValue('2048')
})

test('editing the prompt keeps results until the next run', async ({ page }) => {
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.locator('.reply')).toHaveCount(2)
  await expect(page.locator('.reply .status').first()).toHaveText(/Complete/)
  const prompt = page.getByLabel('Prompt', { exact: true })
  await prompt.fill((await prompt.inputValue()) + ' Add an analogy.')
  await expect(page.locator('.reply')).toHaveCount(2)
  await expect(page.getByText(/These results are from before your changes/)).toBeVisible()
  await page.getByRole('button', { name: 'Restore default' }).click()
  await expect(page.getByText(/These results are from before your changes/)).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Re-evaluate', exact: true })).toBeVisible()
})

test('stacked cards preview long answers and expand on demand', async ({ page }) => {
  const long = Array.from({ length: 40 }, (_, i) => 'Paragraph ' + (i + 1) + '.').join('\n\n')
  await page.route('**/api/v1/comparisons', async (route) => {
    const models = route.request().postDataJSON().models as { modelId: string }[]
    const metrics = { ttftMs: 100, responseTimeMs: 200, outputTokens: 50, estimatedCostUsd: 0.0001 }
    const emit = (event: string, data: unknown) => 'event: ' + event + '\ndata: ' + JSON.stringify(data) + '\n\n'
    const body =
      emit('comparison.started', { comparisonId: 'x', scripted: true }) +
      models
        .map((m, i) => emit('model.completed', { modelId: m.modelId, response: i === 0 ? long : 'Short answer.', metrics, receipt: '' }))
        .join('') +
      emit('metrics.completed', { ttftMs: [], responseTimeMs: [], estimatedCostUsd: [] }) +
      emit('comparison.completed', { status: 'SUCCESS', evaluationStatus: 'DISABLED' })
    await route.fulfill({ contentType: 'text/event-stream', body })
  })
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  await expect(page.getByText('Paragraph 40.')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Show more' })).toHaveCount(0)
  await page.getByRole('button', { name: 'Stacked' }).click()
  const more = page.getByRole('button', { name: 'Show more' })
  await expect(more).toHaveCount(1)
  await expect(page.getByText('Paragraph 40.')).not.toBeInViewport()
  await more.click()
  await expect(page.getByRole('button', { name: 'Show less' })).toHaveAttribute('aria-expanded', 'true')
  await page.getByText('Paragraph 40.').scrollIntoViewIfNeeded()
  await expect(page.getByText('Paragraph 40.')).toBeInViewport()
  await page.getByRole('button', { name: 'Show less' }).click()
  await expect(page.getByRole('button', { name: 'Show more' })).toHaveCount(1)
  // Each stacked card also collapses to its header.
  const collapse = page.getByRole('button', { name: 'Collapse DeepSeek V4.1 Flash 1214' })
  await collapse.click()
  await expect(page.getByText('Paragraph 1.', { exact: true })).toHaveCount(0)
  await expect(page.getByRole('button', { name: 'Show more' })).toHaveCount(0)
  // A collapsed card keeps a one-line summary with time and cost.
  await expect(page.locator('.reply.closed .summary')).toContainText('Paragraph 1')
  await expect(page.locator('.reply.closed .summary-metrics')).toContainText('$')
  await page.getByRole('button', { name: 'Expand DeepSeek V4.1 Flash 1214' }).click()
  await expect(page.getByText('Paragraph 1.', { exact: true })).toBeVisible()
  await expect(page.getByRole('button', { name: 'Show more' })).toHaveCount(1)
  await page.getByRole('button', { name: 'Collapse all' }).click()
  await expect(page.locator('.reply.closed')).toHaveCount(2)
  await page.getByRole('button', { name: 'Expand all' }).click()
  await expect(page.locator('.reply.closed')).toHaveCount(0)
})

test('reasoning effort offers only the levels each model accepts', async ({ page }) => {
  const effort = page.getByLabel('Reasoning effort')
  await page.getByRole('button', { name: 'Settings for Qwen3.8 Max' }).click()
  await expect(effort.locator('option')).toHaveText(['Model default', 'Low', 'Medium', 'High'])
  await page.getByRole('button', { name: 'Close settings' }).click()
  await page.getByRole('button', { name: 'Settings for DeepSeek V4.1 Flash 1214' }).click()
  await expect(effort.locator('option')).toHaveText(['Model default', 'Low', 'Medium', 'High', 'Max'])
})

test('reasoning requests show Thinking until the first token', async ({ page }) => {
  // Hold the request so the cards stay in their waiting state long enough to inspect.
  await page.route('**/api/v1/comparisons', async (route) => {
    await new Promise((resolve) => setTimeout(resolve, 2500))
    await route.continue()
  })
  await page.getByRole('button', { name: 'Run', exact: true }).click()
  const deepseek = page.locator('.reply', { hasText: 'DeepSeek V4.1 Flash 1214' })
  const qwen = page.locator('.reply', { hasText: 'Qwen3.8 Max' })
  // DeepSeek reasons by default. Qwen reasons only when a reasoning effort is set.
  await expect(deepseek.getByRole('status')).toHaveText(/Thinking… \d+ s/)
  await expect(deepseek.getByText('Reasoning before answering.', { exact: false })).toBeVisible()
  await expect(qwen.getByRole('status')).toHaveText('Waiting')
  await expect(deepseek.getByRole('status')).toHaveText(/Complete/, { timeout: 15000 })
})

# Model Eval Playground: Roadmap

**Vision:** Customers should never have to wonder whether they picked the right model, or the right agent. Today the Playground answers that for one prompt. Next, it builds evidence on the customer's own workload, recommends a model, routes to it automatically, and re-checks when new models launch. The same approach then extends from models to agents.

**Why agents differentiate:** Agents are harder to choose than models. Results depend on the agent, its tools and its reasoning effort, and one task can take many model calls. An Agent Playground runs the same task across agents and shows which one gets it right, how fast and at what cost. Adjusting reasoning effort as the task goes, low for simple steps and high for hard ones, saves time and money.

| S No | Theme | Item | Impact | Effort |
| :---: | :---- | :---- | :---: | :---: |
| 1 | Evidence | **Repeated runs:** run a prompt several times per model to show consistency, plus the latency and cost range | High | Low |
| 2 | Evidence | **Batch of prompts:** the customer provides a batch of their own prompts, such as 50 real support questions, and compares models across all of them to see which answers best most often, and at what speed and cost | High | Medium |
| 3 | Evidence | **History:** revisit past comparisons and preferred answers (opt-in) | Medium | Medium |
| 4 | Recommendation | **Auto-suggest and run:** suggest the best model and settings for a prompt and show its response right away | High | Medium |
| 5 | Continuous | **New model alerts:** re-run saved sets when a model launches, and notify only if it's clearly better | High | Medium |
| 6 | Automation | **Routing:** send each request to the cheapest model that meets the quality bar, for example through a DigitalOcean inference router | High | High |
| 7 | Agents | **Agent Playground (differentiating):** compare agents by type, model and reasoning effort, with effort adapting continuously to the task | High | High |
| 8 | Platform | **Model onboarding within a day** of a model reaching the inference platform | Medium | Medium |
| 9 | Platform | **New modalities:** images, then audio | Medium | High |
| 10 | Platform | **Remember the layout preference** (stacked or side by side) | Low | Low |

**Order:** Evidence comes first, because everything else learns from it. Recommendations and alerts build on saved results. Routing comes last, since it affects production traffic. The Agent Playground runs in parallel.

**Success:** time to a confident model choice, with evaluation spend per decision as a guardrail.

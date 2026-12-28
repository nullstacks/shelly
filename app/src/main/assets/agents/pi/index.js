// Shelly for Pi, version 1. Shows this session in the Shelly app, and lets the phone answer prompts from other extensions.
// It never asks before a tool runs, and never changes what Pi does. Every prompt also stays open here in the terminal.
import { connect } from "./bridge.js"

const Mark = Symbol.for("shelly.originals")
const Main = Symbol.for("shelly.main")

export default function (pi) {
  const link = connect("pi")
  if (!link) return
  let working = false
  let file = ""
  let said = ""
  let prompt = ""
  let asks = 0 // questions the phone can answer now
  const calls = new Map() // running tools, by call id
  // Add-ons run subagents in this same process, and each loads this file again. Only the one in the terminal speaks for it.
  const me = {}
  const main = () => globalThis[Main] === me

  const about = (extra) => ({ transcript_path: file, ...extra })
  const settle = () => {
    if (asks > 0) return
    if (working) link.report("Answered", about({ prompt }))
    else link.report(said ? "Stop" : "SessionStart", about({ last_assistant_message: said }))
  }

  /** Offers a question to the phone while [show] waits in the terminal. Whichever is answered first counts. */
  async function race(payload, read, show, outer) {
    const stop = new AbortController()
    let phone
    link.report("PermissionRequest", about(payload))
    asks++
    const question = link.ask(about(payload), (reply) => {
      const value = read(reply)
      if (value === undefined) return
      phone = { value }
      stop.abort()
    })
    try {
      const own = await show(outer ? AbortSignal.any([outer, stop.signal]) : stop.signal)
      return phone ? phone.value : own
    } finally {
      question.close()
      asks--
      settle()
    }
  }

  const question = (text, options, extra) => ({ tool_name: "AskUserQuestion", tool_input: { questions: [{ question: text, options, multiSelect: false, ...extra }] } })
  const first = (reply) => reply?.answers?.[0]

  function wrap(ui) {
    if (!ui || typeof ui.confirm !== "function") return
    const own = ui[Mark] ?? { confirm: ui.confirm, select: ui.select, input: ui.input, custom: ui.custom }
    try {
      Object.defineProperty(ui, Mark, { value: own, configurable: true })
      ui.confirm = (title, message, options) => race(
        { tool_name: "Confirm", tool_input: { title: String(title ?? ""), message: String(message ?? "") } },
        (reply) => reply?.choice === "deny" ? false : reply?.choice === "once" ? true : undefined,
        (signal) => own.confirm(title, message, { ...options, signal }), options?.signal)
      ui.select = (title, list, options) => race(
        question(String(title ?? ""), list.map((label) => ({ label: String(label) })), { custom: false }),
        (reply) => list[first(reply)?.picked?.[0]],
        (signal) => own.select(title, list, { ...options, signal }), options?.signal)
      ui.input = (title, placeholder, options) => race(
        question(String(title ?? ""), [], { custom: true, placeholder }),
        (reply) => typeof first(reply)?.text === "string" ? first(reply).text : undefined,
        (signal) => own.input(title, placeholder, { ...options, signal }), options?.signal)
      ui.custom = (factory, options) => custom(own.custom, factory, options)
    } catch { /* A Pi that doesn't allow this still shows every prompt in the terminal. */ }
  }

  function unwrap(ui) {
    const own = ui?.[Mark]
    if (own) try { Object.assign(ui, own); delete ui[Mark] } catch { /* gone already */ }
  }

  /** pi-ask-user draws its own form. Its answer for one question has a small, fixed shape; anything else is left to the terminal. */
  function custom(show, factory, options) {
    const call = [...calls.values()].findLast((one) => one.name === "ask_user")
    const input = call?.input
    const titles = Array.isArray(input?.options) ? input.options.map((one) => typeof one === "string" ? one : one?.title) : []
    if (!input || typeof input.question !== "string" || input.questions || !titles.length || !titles.every((one) => typeof one === "string")) return show(factory, options)
    let done
    return race(
      { tool_name: "AskUserQuestion", tool_input: { questions: [{ question: input.context ? `${input.question}\n\n${input.context}` : input.question,
        options: input.options.map((one, index) => ({ label: titles[index], description: one?.description })), multiSelect: input.allowMultiple === true, custom: input.allowFreeform !== false }] } },
      (reply) => {
        const picked = (first(reply)?.picked ?? []).map((index) => titles[index])
        const text = first(reply)?.text?.trim()
        if (!done || picked.includes(undefined) || !picked.length && !text) return undefined
        const value = !text ? { kind: "selection", selections: picked } : picked.length ? { kind: "combined", selections: picked, text } : { kind: "freeform", text }
        done(value)
        return value
      },
      () => show((tui, theme, keys, finish) => { done = finish; return factory(tui, theme, keys, finish) }, options))
  }

  const here = (ctx) => { file = ctx.sessionManager?.getSessionFile?.() ?? file }
  const on = (name, act) => pi.on(name, (event, ctx) => { try { if (main() || name === "session_start") act(event, ctx) } catch { /* never get in Pi's way */ } })

  on("session_start", (event, ctx) => {
    if (ctx.mode !== "tui" || globalThis[Main] && !main()) return
    globalThis[Main] = me
    here(ctx)
    wrap(ctx.ui)
    working = false
    said = ""
    link.report("SessionStart", about({ source: event.reason }))
  })
  on("before_agent_start", (event, ctx) => { here(ctx); prompt = event.prompt ?? ""; said = "" })
  on("agent_start", (_, ctx) => { here(ctx); if (!working) { working = true; link.report("UserPromptSubmit", about({ prompt })) } })
  on("message_end", (event) => {
    if (event.message?.role !== "assistant") return
    const text = event.message.content?.filter?.((part) => part.type === "text").map((part) => part.text).join("\n")
    if (text) said = text
  })
  on("tool_call", (event) => { calls.set(event.toolCallId, { name: event.toolName, input: event.input }) })
  on("tool_execution_end", (event) => { calls.delete(event.toolCallId); link.tool() })
  on("agent_settled", (event, ctx) => {
    here(ctx)
    working = false
    calls.clear()
    link.report(event.aborted ? "Stopped" : "Stop", about({ last_assistant_message: said }))
  })
  // A form Shelly can't answer. While Pi works, say that it waits. When it doesn't, someone at the terminal opened it.
  on("ui_prompt_start", (event) => { if (working && asks === 0) link.report("PermissionRequest", about({ tool_name: "", title: event.title ?? "" })) })
  on("ui_prompt_end", () => { if (working) settle() })
  on("session_shutdown", (event, ctx) => {
    unwrap(ctx.ui)
    link.leave()
    if (event.reason === "quit") link.report("SessionEnd", about({}))
    delete globalThis[Main]
  })

  // This one answers through a channel its author documents for exactly this.
  const forms = new Map()
  pi.events?.on("rpiv:ask-user:prompt", (event) => {
    const id = event?.toolCallId
    if (!main() || !id || !Array.isArray(event.questions)) return
    const payload = about({ tool_name: "AskUserQuestion", tool_input: { questions: event.questions.map((one) => ({
      question: one.question, header: one.header, options: one.options, multiSelect: one.multiSelect, custom: true })) } })
    asks++
    link.report("PermissionRequest", payload)
    forms.set(id, link.ask(payload, (reply) => pi.events.emit("rpiv:ask-user:answer", { toolCallId: id, answers: (reply?.answers ?? []).map((one, index) => ({
      questionIndex: index, ...(one.picked?.length ? { optionIndexes: one.picked } : {}), ...(one.text ? { text: one.text } : {}) })) })))
  })
  pi.events?.on("rpiv:ask-user:blocked", (event) => {
    const form = event?.active === false && forms.get(event.toolCallId)
    if (!form) return
    forms.delete(event.toolCallId)
    form.close()
    asks--
    settle()
  })
}

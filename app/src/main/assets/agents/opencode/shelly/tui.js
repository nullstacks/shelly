// Shelly for OpenCode 2, version 1. Shows this terminal's session in the Shelly app and lets the phone answer its prompts.
// Every prompt also stays open here in the terminal, and whichever is answered first counts.
import { blank, chat, connect } from "./bridge.js"
import { copy, formQuestions, formAnswer, permission } from "./convert.js"

export default {
  id: "shelly.tui",
  setup(context) {
    const link = connect("opencode")
    if (!link) return
    const { data, client, ui } = context
    const asks = new Map()
    const synced = new Set()
    let current = ""
    let log = null
    let last = ""
    let timer

    const session = () => { const route = ui.router.current(); return route.type === "session" ? route.sessionID : "" }
    const family = (id) => { try { return data.session.family(id) } catch { return [id] } }

    function offer(id, payload, answer) {
      if (asks.has(id)) return
      asks.set(id, link.ask({ transcript_path: log?.file, ...payload }, (reply) => { Promise.resolve().then(() => answer(reply)).catch(() => {}) }))
    }

    function update() {
      timer = undefined
      const id = session()
      if (id !== current) { current = id; log = id ? chat("opencode", id) : null; last = "" }
      if (!id) return state("SessionStart", {})
      if (!synced.has(id)) { synced.add(id); Promise.all([data.session.message.sync(id), data.session.permission.sync(id), data.session.form.sync(id)]).then(later, () => {}) }
      const info = data.session.get(id)
      const messages = data.session.message.list(id) ?? []
      const members = family(id)
      const children = new Map()
      for (const child of members) if (child !== id) {
        const inner = chatOf(child)
        inner.sync(copy(data.session.message.list(child) ?? [], data.session.get(child), {}))
        children.set(child, { file: inner.file, running: data.session.status(child) === "running" })
      }
      log.sync(copy(messages, info, { children }))

      const waiting = new Set()
      let about = {}
      for (const member of members) {
        for (const request of data.session.permission.list(member) ?? []) {
          waiting.add(request.id)
          const tool = data.session.message.get(member, request.source?.messageID ?? "")?.content?.find((part) => part.id === request.source?.id)
          about = permission(request, tool)
          offer(request.id, about, (reply) => client.permission.reply({ sessionID: member, requestID: request.id,
            decision: { once: "once", always: "always" }[reply.choice] ?? "reject", ...(reply.note ? { message: reply.note } : {}) }))
        }
        for (const form of data.session.form.list(member) ?? []) {
          const questions = formQuestions(form)
          about = questions ? { tool_name: "AskUserQuestion", tool_input: { questions } } : { tool_name: "", title: form.title }
          waiting.add(form.id)
          if (questions) offer(form.id, about, (reply) => data.session.form.reply({ sessionID: member, formID: form.id, answer: formAnswer(form, reply) }))
        }
      }
      for (const [key, ask] of asks) if (!waiting.has(key)) { ask.close(); asks.delete(key) }

      const users = messages.filter((one) => one.type === "user")
      const said = messages.findLast((one) => one.type === "assistant")?.content?.findLast((part) => part.type === "text")?.text
      const ended = messages.findLast((one) => one.type === "idle")
      if (waiting.size) state("PermissionRequest", about, [...waiting].join())
      else if (data.session.status(id) === "running") state(last.startsWith("PermissionRequest") || last.startsWith("Answered") ? "Answered" : "UserPromptSubmit", { prompt: users.at(-1)?.text })
      else if (!users.length) state("SessionStart", {})
      else state((ended?.outcome ?? info?.outcome) === "interrupted" ? "Stopped" : "Stop", { last_assistant_message: said })
    }

    const inner = new Map()
    const chatOf = (id) => inner.get(id) ?? inner.set(id, chat("opencode", id)).get(id)

    function state(event, payload, detail = "") {
      const next = `${event} ${current} ${detail}`
      if (next === last) return
      last = next
      link.report(event, { transcript_path: log?.file ?? blank("opencode"), ...payload })
    }

    // Text arrives in many small pieces. Look at most twice a second.
    function later() { timer ??= setTimeout(() => { try { update() } catch { /* never get in OpenCode's way */ } }, 500) }
    const stop = data.listen(({ details }) => { if (details.type.startsWith("session.tool.")) link.tool(); later() })
    // Moving to another session is not an event.
    const watch = setInterval(() => { if (session() !== current) later() }, 1000)
    watch.unref?.()
    later()
    return () => { stop(); clearInterval(watch); clearTimeout(timer); link.leave(); link.report("SessionEnd", {}) }
  },
}

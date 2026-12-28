// Shelly for OpenCode 1, version 1. Shows the running session in the Shelly app and lets the phone answer its prompts.
// Every prompt also stays open in the terminal, and whichever is answered first counts.
// OpenCode 2 loads this file too, but there the work happens in shelly/tui.js.
import { blank, chat, connect } from "./shelly/bridge.js"
import { copy, permission } from "./shelly/convert.js"

/** OpenCode 1 messages in the form of OpenCode 2's. */
export const later = (messages) => {
  let typed = false // the user ran a command with "!"
  return messages.flatMap(({ info, parts }) => {
    if (info.role === "user") {
      typed = parts.some((part) => part.type === "text" && part.synthetic && part.text?.startsWith("The following tool was executed by the user"))
      if (typed) return []
      if (parts.some((part) => part.type === "compaction")) return [{ id: info.id, type: "compaction" }]
      const text = parts.filter((part) => part.type === "text" && !part.synthetic && !part.ignored).map((part) => part.text).join("\n")
      const files = parts.filter((part) => part.type === "file")
      return text.trim() || files.length ? [{ id: info.id, type: "user", text, files }] : []
    }
    if (info.summary) return []
    const command = typed && parts.find((part) => part.type === "tool" && part.tool === "bash")
    if (command) {
      const { state } = command
      return [{ id: info.id, type: "shell", command: state.input?.command, output: { output: state.output ?? state.metadata?.output ?? state.error }, exit: state.metadata?.exit, status: state.status === "running" ? "running" : "exited" }]
    }
    const content = parts.map((part) => part.type !== "tool" ? part : { id: part.id, type: "tool", name: part.tool, callID: part.callID, state: {
      status: part.state.status, input: part.state.input, metadata: part.state.metadata, error: part.state.error ? { message: part.state.error } : undefined,
      content: [{ type: "text", text: part.state.output ?? "" }, ...(part.state.attachments ?? [])] } })
    const stopped = info.error && { id: `${info.id}.end`, type: "idle", outcome: info.error.name === "MessageAbortedError" ? "interrupted" : "failed", error: { message: info.error.data?.message ?? info.error.name } }
    return [{ id: info.id, type: "assistant", content }, ...(stopped ? [stopped] : [])]
  })
}

async function server({ client }) {
  const link = connect("opencode")
  if (!link) return {}
  const sessions = new Map() // id → { info, messages, busy, log }
  const asks = new Map() // request → { session, about, ask }
  let current = ""
  let last = ""
  let timer

  function entry(id) {
    let one = sessions.get(id)
    if (one) return one
    one = { info: undefined, messages: new Map(), busy: false, log: chat("opencode", id) }
    sessions.set(id, one)
    one.loaded = Promise.all([client.session.get({ path: { id } }), client.session.messages({ path: { id }, query: { limit: 400 } })]).then(([info, list]) => {
      one.info ??= info.data
      // What arrived as an event meanwhile is newer.
      const newer = one.messages
      one.messages = new Map((list.data ?? []).map((item) => [item.info.id, { info: item.info, parts: new Map(item.parts.map((part) => [part.id, part])) }]))
      for (const [key, item] of newer) {
        const known = one.messages.get(key)
        if (!known) one.messages.set(key, item)
        else { known.info = { ...known.info, ...item.info }; for (const [part, value] of item.parts) known.parts.set(part, value) }
      }
      soon()
    }).catch(() => {})
    return one
  }
  const root = (id) => { for (let hops = 0; hops < 8; hops++) { const parent = sessions.get(id)?.info?.parentID; if (!parent) break; id = parent } return id }
  const message = (one, id) => one.messages.get(id) ?? one.messages.set(id, { info: { id }, parts: new Map() }).get(id)
  const listed = (one) => later([...one.messages.values()].filter((item) => item.info.role).sort((a, b) => a.info.id < b.info.id ? -1 : 1).map(({ info, parts }) => ({ info, parts: [...parts.values()] })))

  function state(event, payload, detail = "") {
    const next = `${event} ${current} ${detail}`
    if (next === last) return
    last = next
    link.report(event, { transcript_path: sessions.get(current)?.log.file ?? blank("opencode"), ...payload })
  }

  function update() {
    timer = undefined
    if (!current) return state("SessionStart", {})
    const one = sessions.get(current)
    const children = new Map()
    for (const [id, child] of sessions) if (id !== current && root(id) === current) { child.log.sync(copy(listed(child), child.info, {})); children.set(id, { file: child.log.file, running: child.busy }) }
    const messages = listed(one)
    const answer = [...one.messages.values()].findLast((item) => item.info.role === "assistant")?.info
    one.log.sync(copy(messages, { title: one.info?.title, revert: one.info?.revert, model: answer && { id: answer.modelID }, agent: answer?.mode ?? answer?.agent }, { children }))
    const open = [...asks.entries()].filter(([, ask]) => root(ask.session) === current)
    const said = messages.findLast((item) => item.type === "assistant")?.content.findLast((part) => part.type === "text")?.text
    if (open.length) state("PermissionRequest", open.at(-1)[1].about, open.map(([id]) => id).join())
    else if (one.busy) state(/^(PermissionRequest|Answered)/.test(last) ? "Answered" : "UserPromptSubmit", { prompt: messages.findLast((item) => item.type === "user")?.text })
    else if (!messages.length) state("SessionStart", {})
    else state(messages.at(-1).outcome === "interrupted" ? "Stopped" : "Stop", { last_assistant_message: said })
  }
  function soon() { timer ??= setTimeout(() => { try { update() } catch { /* never get in OpenCode's way */ } }, 500) }

  const post = (url, requestID, body) => client._client.post({ url, path: { requestID }, body, headers: { "Content-Type": "application/json" } })
  function offer(id, session, about, answer) {
    if (asks.has(id)) return
    const ask = link.ask({ transcript_path: sessions.get(root(session))?.log.file, ...about }, (reply) => { Promise.resolve().then(() => answer(reply)).catch(() => {}) })
    asks.set(id, { session, about, ask })
  }
  const settle = (id) => { asks.get(id)?.ask.close(); asks.delete(id) }

  async function event({ event: { type, properties: it } }) {
    if (it?.sessionID && !type.startsWith("session.deleted")) entry(it.sessionID)
    const one = sessions.get(it?.sessionID ?? it?.info?.id)
    if (type === "session.created" || type === "session.updated") { entry(it.info.id).info = it.info; if (!it.info.parentID && type === "session.created") current = it.info.id }
    else if (type === "session.deleted") { sessions.delete(it.info.id); if (current === it.info.id) current = "" }
    else if (type === "message.updated") { const item = message(entry(it.info.sessionID), it.info.id); item.info = it.info; if (it.info.role === "user") { await entry(it.info.sessionID).loaded; current = root(it.info.sessionID) } }
    else if (type === "message.removed") one.messages.delete(it.messageID)
    else if (type === "message.part.updated") { message(entry(it.part.sessionID), it.part.messageID).parts.set(it.part.id, { ...it.part }); if (it.part.type === "tool") link.tool() }
    else if (type === "message.part.delta") { const part = one.messages.get(it.messageID)?.parts.get(it.partID); if (part && it.field === "text") part.text = (part.text ?? "") + it.delta }
    else if (type === "message.part.removed") one.messages.get(it.messageID)?.parts.delete(it.partID)
    else if (type === "session.status") one.busy = it.status.type !== "idle"
    else if (type === "session.idle") one.busy = false
    else if (type === "permission.asked") {
      await one.loaded
      const tool = it.tool && [...(one.messages.get(it.tool.messageID)?.parts.values() ?? [])].find((part) => part.callID === it.tool.callID)
      offer(it.id, it.sessionID, permission(it, tool), (reply) => post("/permission/{requestID}/reply", it.id,
        { reply: { once: "once", always: "always" }[reply.choice] ?? "reject", ...(reply.note ? { message: reply.note } : {}) }))
    } else if (type === "question.asked") {
      const questions = it.questions.map((ask) => ({ question: ask.question, header: ask.header, multiSelect: ask.multiple === true, options: ask.options, custom: ask.custom !== false }))
      offer(it.id, it.sessionID, { tool_name: "AskUserQuestion", tool_input: { questions } }, (reply) => post("/question/{requestID}/reply", it.id,
        { answers: it.questions.map((ask, index) => { const { picked = [], text } = reply.answers[index]; return [...picked.map((at) => ask.options[at]?.label).filter(Boolean), ...(text ? [text] : [])] }) }))
    } else if (type === "permission.replied" || type === "question.replied" || type === "question.rejected") settle(it.requestID)
    else return
    soon()
  }

  soon()
  return {
    event: (input) => event(input).catch(() => {}),
    dispose: async () => { clearTimeout(timer); for (const id of [...asks.keys()]) settle(id); link.leave(); link.report("SessionEnd", {}) },
  }
}

export default { id: "shelly.v1", setup() {}, server }

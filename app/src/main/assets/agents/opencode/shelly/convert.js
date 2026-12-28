// Turns OpenCode's messages, permissions and forms into the plain rows Shelly reads.
import { clip, image, small } from "./bridge.js"

const pictures = (files) => files.filter((one) => (one.mime ?? "").startsWith("image/")).map((one) => {
  const uri = one.uri ?? one.url ?? one.source?.uri ?? one.source?.path ?? ""
  const data = one.data ?? (uri.startsWith("data:") ? uri : undefined)
  return data ? image(data, one.mime) : uri.startsWith("file://") ? decodeURIComponent(uri.slice(7)) : uri.startsWith("/") ? uri : undefined
}).filter(Boolean)

/** OpenCode 2 messages. [children] maps a subagent's session to { file, running }, where file is the copy of its conversation. */
export function copy(messages, info, { children = new Map() }) {
  const rows = [{ id: "meta", k: "meta", title: info?.title, model: info?.model?.id ?? info?.model?.modelID, mode: info?.agent }]
  const hidden = info?.revert?.messageID
  for (const one of messages) {
    if (hidden && one.id >= hidden) break
    if (one.type === "user") rows.push({ id: one.id, k: "prompt", text: clip(one.text), images: pictures(one.files ?? []) })
    else if (one.type === "shell") rows.push({ id: one.id, k: "shell", command: clip(one.command), output: clip(one.output?.output, 20_000), exit: one.exit, done: one.status !== "running" })
    else if (one.type === "compaction") { if (one.status !== "running") rows.push({ id: one.id, k: "notice", text: one.status === "failed" ? "Couldn’t compact the conversation" : "Conversation compacted" }) }
    else if (one.type === "idle") {
      if (one.outcome === "interrupted") rows.push({ id: one.id, k: "notice", text: "Stopped" })
      else if (one.outcome === "failed") rows.push({ id: one.id, k: "notice", text: one.error?.message || "OpenCode reported an error" })
    } else if (one.type === "assistant") (one.content ?? []).forEach((part, index) => {
      const id = `${one.id}.${part.id ?? index}`
      if (part.type === "text") { if (part.text?.trim()) rows.push({ id, k: "reply", text: clip(part.text) }) }
      else if (part.type === "reasoning") { if (part.text?.trim()) rows.push({ id, k: "thought", text: clip(part.text, 20_000) }) }
      else if (part.type === "tool") {
        const state = part.state
        const content = state.content ?? []
        const child = state.metadata?.sessionID ?? state.metadata?.sessionId
        rows.push({ id, k: "step", tool: part.name, input: typeof state.input === "object" ? small(state.input) : {},
          output: clip(state.error?.message ?? content.filter((item) => item.type === "text").map((item) => item.text).join("\n"), 20_000),
          state: state.status === "completed" ? "done" : state.status === "error" ? "failed" : "running",
          patch: patch(state.metadata), images: pictures(content.filter((item) => item.type !== "text")), child: children.get(child)?.file, childRunning: children.get(child)?.running })
      }
    })
  }
  return rows
}

function patch(metadata) {
  const files = Array.isArray(metadata?.files) ? metadata.files.map((one) => one.patch ?? one.diff).filter((one) => typeof one === "string") : []
  const text = files.length ? files.join("\n") : metadata?.diff ?? metadata?.patch ?? metadata?.filediff?.patch
  return typeof text === "string" ? clip(text, 60_000) : undefined
}

/** A permission in the form of the tool call it is about. */
export function permission(request, tool) {
  const input = tool && typeof tool.state?.input === "object" ? tool.state.input : {}
  const resources = request.resources ?? request.patterns ?? []
  const save = request.save ?? request.always ?? []
  return { tool_name: tool?.name ?? tool?.tool ?? request.action ?? request.permission,
    tool_input: Object.keys(input).length ? input : { ...request.metadata, resources },
    detail: `${request.action ?? request.permission}: ${resources.join(", ")}`, message: request.message, patch: patch(request.metadata),
    choices: ["once", ...(save.length ? ["always"] : [])], always: save.join(", ") }
}

/** Null when any field is one Shelly can't show. Such a form is answered in the terminal. */
export function formQuestions(form) {
  const fields = form.fields.filter((one) => !one.hidden)
  if (!fields.length || fields.some((one) => !["string", "multiselect", "boolean"].includes(one.type) || one.when?.length || one.format || one.pattern)) return null
  return fields.map((one) => ({ question: [one.title, one.description].filter(Boolean).join("\n") || form.title, multiSelect: one.type === "multiselect",
    options: one.type === "boolean" ? [{ label: "Yes" }, { label: "No" }] : (one.options ?? []).map((item) => ({ label: item.label, description: item.description })),
    custom: one.type !== "boolean" && (one.custom === true || !one.options?.length), placeholder: one.placeholder }))
}

export function formAnswer(form, reply) {
  const answer = {}
  form.fields.filter((one) => !one.hidden).forEach((one, index) => {
    const { picked = [], text } = reply.answers[index]
    const values = picked.map((at) => one.options?.[at]?.value)
    if (one.type === "boolean") answer[one.key] = picked[0] === 0
    else if (one.type === "multiselect") answer[one.key] = [...values, ...(text ? [text] : [])]
    else answer[one.key] = text || values[0]
  })
  return answer
}

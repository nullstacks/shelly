// Shelly bridge, version 1. Shared by Shelly's Pi extension and OpenCode plugin.
//
// Writes what the agent is doing to ~/.shelly/run, where the Shelly app reads it over SSH, and picks up answers
// given on the phone. It opens no ports and sends nothing anywhere. Files are readable only by you.
// To remove it, use Host setup in Shelly, or delete the folder this file is in.
import fs from "node:fs"
import os from "node:os"
import path from "node:path"
import crypto from "node:crypto"
import { fileURLToPath } from "node:url"

const base = path.join(os.homedir(), ".shelly")
const self = fileURLToPath(import.meta.url)
const run = path.join(base, "run")
const TEXT = 100_000
const OUTPUT = 20_000
const ITEMS = 400
const BYTES = 8_000_000

const quiet = (work) => { try { return work() } catch { return undefined } }
const now = () => Math.floor(Date.now() / 1000)
const clip = (text, limit = TEXT) => {
  const value = typeof text === "string" ? text : text == null ? "" : String(text)
  return value.length > limit ? value.slice(0, limit) + `\n… ${value.length - limit} more characters` : value
}

/** Shortens long text anywhere in a tool's input, so that one row stays small. */
export function small(value, limit = OUTPUT, depth = 0) {
  if (typeof value === "string") return clip(value, limit)
  if (depth > 6) return undefined
  if (Array.isArray(value)) return value.slice(0, 200).map((item) => small(item, limit, depth + 1))
  if (value && typeof value === "object") return Object.fromEntries(Object.entries(value).slice(0, 100).map(([key, item]) => [key, small(item, limit, depth + 1)]))
  return value
}

function put(file, text) { // other readers never see half a file
  const next = `${file}.${process.pid}.tmp`
  fs.writeFileSync(next, text + "\n", { mode: 0o600 })
  fs.renameSync(next, file)
}

/** Names the terminal this runs in, as agent.sh does. Herdr clears the tmux variables, so when both are there, tmux is inside. */
export function place(env = process.env) {
  const server = (env.TMUX || "").split(",")[1]
  if (/^\d+$/.test(server || "") && /^%\d+$/.test(env.TMUX_PANE || "")) return `${server}.${env.TMUX_PANE.slice(1)}`
  const pane = env.HERDR_PANE_ID || ""
  if (!env.HERDR_SOCKET_PATH || !/^[A-Za-z0-9._:-]+$/.test(pane)) return null
  const name = /\/sessions\/([^/]+)\/[^/]+$/.exec(env.HERDR_SOCKET_PATH)?.[1] ?? "default"
  return /^[A-Za-z0-9._-]+$/.test(name) ? `herdr-${name}.${pane}` : null
}

/** Null outside tmux and Herdr, where Shelly has nothing to show. */
export function connect(agent) {
  const key = place()
  if (!key) return null
  const open = new Set()
  let swept = 0

  // Taking the helper away turns this off at once, even in an agent that is already running.
  const ready = () => quiet(() => {
    if (!fs.existsSync(path.join(base, "agent.sh")) || !fs.existsSync(self)) return false
    for (const name of ["state", "ask", "answer", "chat"]) fs.mkdirSync(path.join(run, name), { recursive: true, mode: 0o700 })
    if (Date.now() - swept > 3_600_000) {
      swept = Date.now()
      for (const name of ["state", "ask", "answer", "chat"]) for (const file of fs.readdirSync(path.join(run, name))) quiet(() => {
        const full = path.join(run, name, file)
        if (Date.now() - fs.statSync(full).mtimeMs > 86_400_000) fs.unlinkSync(full)
      })
    }
    return true
  }) === true

  const row = (event) => [agent, event, key, now()].join("\t")
  const report = (event, payload = {}) => { if (ready()) quiet(() => put(path.join(run, "state", `${key}.main`), `E\t${row(event)}\t${JSON.stringify(small(payload, 4_000))}`)) }
  const tool = () => { if (ready()) quiet(() => put(path.join(run, "state", `${key}.tool`), `T\t${row("PostToolUse")}`)) }

  /** Offers a question to the phone. The agent's own prompt stays open: [close] this once that one is answered. */
  function ask(payload, answered) {
    if (!ready()) return { close() {} }
    const id = `${key}.${process.pid}.${crypto.randomBytes(12).toString("hex")}`
    const files = [path.join(run, "ask", id), path.join(run, "answer", id)]
    const clear = () => files.forEach((file) => quiet(() => fs.unlinkSync(file)))
    const close = () => { clearInterval(timer); open.delete(clear); clear() }
    let refreshed = Date.now()
    const timer = setInterval(() => quiet(() => {
      if (Date.now() - refreshed > 60000) {
        refreshed = Date.now()
        const time = new Date(refreshed)
        fs.utimesSync(files[0], time, time)
      }
      if (!fs.existsSync(files[1])) return
      const text = fs.readFileSync(files[1], "utf8")
      close()
      answered(JSON.parse(text))
    }), 250)
    timer.unref?.()
    open.add(clear)
    quiet(() => put(files[0], `Q\t${row("PermissionRequest")}\t${id}\t${JSON.stringify(small(payload))}`))
    return { close }
  }

  // Left behind by an earlier agent in this pane that was killed.
  if (ready()) quiet(() => { for (const file of fs.readdirSync(path.join(run, "ask"))) if (file.startsWith(`${key}.`)) quiet(() => fs.unlinkSync(path.join(run, "ask", file))) })
  const leave = () => { for (const clear of open) clear() }
  process.once("exit", leave)
  return { key, report, tool, ask, leave }
}

/** Where a conversation will be once it has started. */
export const blank = (agent) => path.join(run, "chat", `${agent}-new.jsonl`)

/** Keeps an image next to the conversation and returns its path. */
export function image(data, mime = "") {
  return quiet(() => {
    const bytes = Buffer.from(String(data).replace(/^data:[^,]*,/, ""), "base64")
    if (!bytes.length || bytes.length > 10_000_000) return undefined
    const name = crypto.createHash("sha256").update(bytes).digest("hex").slice(0, 24)
    const file = path.join(run, "chat", `${name}.${(mime.split("/")[1] || "png").replace(/[^a-z0-9]/g, "").slice(0, 5)}`)
    if (!fs.existsSync(file)) fs.writeFileSync(file, bytes, { mode: 0o600 })
    return file
  })
}

/** A private copy of one conversation, for agents that keep theirs in a database. One JSON object per line; a later line with the same id replaces the earlier one. */
export function chat(agent, session) {
  const file = path.join(run, "chat", `${agent}-${String(session).replace(/[^A-Za-z0-9_-]/g, "")}.jsonl`)
  let known = new Map()
  let lines = 0
  let bytes = 0
  let limit = 0
  function rewrite(items) {
    const kept = items.slice(-ITEMS)
    known = new Map(kept)
    let text = kept.map(([, line]) => line).join("\n")
    while (text.length > BYTES && kept.length > 1) { kept.splice(0, Math.ceil(kept.length / 2)); text = kept.map(([, line]) => line).join("\n") }
    put(file, text)
    lines = kept.length
    bytes = text.length
    // Text that is still being written is saved many times over.
    limit = bytes * 2 + 500_000
  }
  return {
    file,
    /** Makes the copy match [items], each { id, ... }, writing only what changed. */
    sync(items) {
      quiet(() => {
        if (!fs.existsSync(path.join(run, "chat"))) return
        const next = items.slice(-ITEMS).map((item) => [item.id, JSON.stringify(item)])
        const ids = [...known.keys()]
        const start = ids.indexOf(next[0]?.[0])
        // Items were taken away or reordered, so lines can't simply be added.
        const grown = start >= 0 && ids.slice(start).every((id, index) => next[index]?.[0] === id)
        const changed = next.filter(([id, line]) => known.get(id) !== line)
        if (!grown || !fs.existsSync(file) || lines + changed.length > next.length * 2 + 200 || bytes > limit) {
          if (changed.length || !grown || !fs.existsSync(file)) rewrite(next)
          return
        }
        if (!changed.length) return
        const text = changed.map(([, line]) => line).join("\n") + "\n"
        fs.appendFileSync(file, text, { mode: 0o600 })
        for (const [id, line] of changed) known.set(id, line)
        lines += changed.length
        bytes += text.length
      })
    },
  }
}

export { clip }

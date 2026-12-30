#!/bin/sh
# Shelly agent helper, version 2.
#
# Lets the Shelly app show what coding agents in tmux and Herdr are doing, and answer their questions.
#   agent.sh hook AGENT EVENT   called by the agent, with the event as JSON on standard input
#   agent.sh watch NAMES        run by Shelly over SSH while the app is connected
#
# It opens no ports and sends nothing anywhere. Events stay in ~/.shelly/run, readable only by you.
# To remove it, use Host setup in Shelly, or delete ~/.shelly and the hooks that mention it.
umask 077
base="$HOME/.shelly"
run="$base/run"

now() { date +%s; }

# Kept for hosts that have not reviewed the new hook settings yet.
phone() {
    seen=$(cat "$run/lease" 2>/dev/null) || return 1
    case $seen in ''|*[!0-9]*) return 1 ;; esac
    [ $(($(now) - seen)) -le 12 ]
}

put() { # file, text: other readers never see half a file
    printf '%s\n' "$2" > "$1.$$.tmp" && mv -f "$1.$$.tmp" "$1"
}

# The agent's own record of the conversation. The first match is the agent's, never text from a tool.
transcript() {
    case $1 in *'"transcript_path":"'*) ;; *) return ;; esac
    rest=${1#*'"transcript_path":"'}
    printf %s "${rest%%'"'*}"
}

# Whether the call this request is about got its result after byte $3 of the record.
# Agents ask about several calls at once, so another call's result says nothing about this one.
settled() { # record, payload, size
    case $2 in *'"tool_use_id":"'*)
        use=${2#*'"tool_use_id":"'}
        use=${use%%'"'*}
        if [ -n "$use" ]; then
            tail -c +$(($3 + 1)) "$1" | grep -qF "\"tool_use_id\":\"$use\""
            return $?
        fi ;;
    esac
    tool=${2#*'"tool_name":"'}
    input=${2#*'"tool_input":'}
    [ "$input" != "$2" ] || return 1
    # Older hooks lack a call ID. Match the input object, regardless of which fields follow it.
    input=$(printf '%s\n' "$input" | LC_ALL=C awk '{
        for (i=1; i<=length; i++) {
            c=substr($0,i,1)
            if (quoted && c=="\\") { i++; continue }
            if (c=="\"") quoted=!quoted
            if (quoted) continue
            if (c=="{") depth++
            if (c=="}" && --depth==0) { print substr($0,1,i); exit }
        }
    }')
    [ -n "$input" ] || return 1
    call="\"name\":\"${tool%%'"'*}\",\"input\":$input"
    line=$(tail -n 60 "$1" | LC_ALL=C grep -F -e "$call" | tail -n 1)
    [ -n "$line" ] || return 1
    line=${line%%"$call"*}
    line=${line##*'"id":"'}
    tail -c +$(($3 + 1)) "$1" | grep -qF "\"tool_use_id\":\"${line%%'"'*}\""
}

# The Herdr sessions that run now, by name. Asking never starts one.
herdr_sessions() {
    list=$(herdr session list --json 2>/dev/null) || return 1
    case $list in *'"sessions":'*) ;; *) return 1 ;; esac
    printf '%s\n' "$list" | tr '{' '\n' | grep '"running":true' | sed -n 's/.*"name":"\([A-Za-z0-9._-]*\)".*/\1/p'
}

# One line of JSON for each pane, on standard input the answer to "pane list". Quotes inside of text are escaped,
# so these characters only occur between panes.
each_pane() { awk '{ gsub(/},[{]"/, "}\n{\""); print }'; }

value() { # name, JSON
    case $2 in *"\"$1\":"*) ;; *) return ;; esac
    rest=${2#*"\"$1\":"}
    case $rest in '"'*) rest=${rest#'"'}; printf %s "${rest%%'"'*}" ;; *) printf %s "${rest%%[!0-9]*}" ;; esac
}

# Prints "SERVER PANE" for the terminal this runs in. Herdr clears the tmux variables, so when both are there, tmux is inside.
place() {
    if [ -n "$TMUX_PANE" ] && [ -n "$TMUX" ]; then
        server=${TMUX#*,}
        echo "${server%%,*} $TMUX_PANE"
    elif [ -n "$HERDR_PANE_ID" ] && [ -n "$HERDR_SOCKET_PATH" ]; then
        name=default
        case $HERDR_SOCKET_PATH in */sessions/*/*) name=${HERDR_SOCKET_PATH%/*}; name=${name##*/} ;; esac
        case $name$HERDR_PANE_ID in *[!A-Za-z0-9._:-]*) return ;; esac
        echo "herdr-$name $HERDR_PANE_ID"
    fi
}

# The same fields as tmux gives below, for each Codex in Herdr.
herdr_codex() {
    command -v herdr > /dev/null || return
    for name in $(herdr_sessions); do
        herdr --session "$name" pane list 2>/dev/null | each_pane | grep '"agent":"codex"' | while read -r row; do
            pane=$(value pane_id "$row")
            shell=$(value shell_pid "$(herdr --session "$name" pane process-info --pane "$pane" 2>/dev/null)")
            [ -n "$shell" ] && printf 'herdr-%s//:%s//:%s//:%s//:%s\n' "$name" "$pane" "$(ps -o tty= -p "$shell" | tr -d ' ')" "$(value foreground_cwd "$row")" "$(value terminal_title "$row")"
        done
    done
}

# Prints "SERVER PANE" for a Codex event, or nothing when that isn't certain.
# Codex may run hooks from a background process it shares between sessions. That one keeps the
# TMUX_PANE it was first started with, so look at terminals instead: first the one this process
# belongs to, then the only Codex in the event's folder, then the one that shows the event's title.
codex_pane() { # payload
    HOOK_CWD= HOOK_NAME=
    case $1 in *'"cwd":"'*) HOOK_CWD=${1#*'"cwd":"'}; HOOK_CWD=${HOOK_CWD%%'"'*} ;; esac
    case $1 in *'"session_id":"'*)
        id=${1#*'"session_id":"'}; id=${id%%'"'*}
        HOOK_NAME=$(grep -F "\"id\":\"$id\"" "${CODEX_HOME:-$HOME/.codex}/session_index.jsonl" 2>/dev/null | tail -n 1 | sed -n 's/.*"thread_name":"\([^"\\]*\)".*/\1/p') ;;
    esac
    export HOOK_CWD HOOK_NAME
    {
        ps -A -o pid,ppid,tty,args 2>/dev/null
        echo //:
        LC_ALL=${LC_ALL:-C.UTF-8} tmux -u list-panes -a -F '#{pid}//:#{pane_id}//:#{pane_tty}//:#{pane_current_path}//:#{pane_title}' 2>/dev/null
        herdr_codex
    } | awk -v pid="$PPID" '
        $0 == "//:" { panes = 1; next }
        !panes { up[$1] = $2; tty[$1] = $3; if ($0 ~ / app-server( |$)/) shared[$1] = 1; else if ($3 != "?" && $4 ~ /(^|\/)codex$/ && $0 !~ / --no-daemon/) codex[$3] = 1; next }
        { n = split($0, f, "//:"); t = f[3]; sub(/^\/dev\//, "", t); at[t] = f[1] " " f[2]
          if (codex[t] && f[4] == ENVIRON["HOOK_CWD"]) { near++; one = at[t]
            if (ENVIRON["HOOK_NAME"] != "" && index(f[5], ENVIRON["HOOK_NAME"])) { named++; that = at[t] } } }
        END {
            # The shared process is a child of whichever Codex came first, so stop there.
            for (i = 0; i < 6 && pid > 1 && !(pid in shared); i++) { if (tty[pid] in at) { print at[tty[pid]]; exit } pid = up[pid] }
            # A Codex outside tmux and Herdr could be the one in this folder.
            for (t in codex) if (!(t in at)) outside = 1
            if (near == 1 && !outside) print one; else if (named == 1) print that
        }'
}

hook() {
    agent=$1 event=$2 mode=$3
    # Read everything, even when ignoring it, so the agent never gets a broken pipe.
    case $agent$event in claudePostToolUse) cat > /dev/null; payload='{}' ;; *) payload=$(tr '\r\n' '  ') ;; esac
    if [ "$agent" = codex ]; then
        found=$(codex_pane "$payload")
        [ -n "$found" ] || return 0
        server=${found% *} target=${found#* }
    else
        found=$(place)
        [ -n "$found" ] || return 0
        server=${found% *} target=${found#* }
    fi
    pane="$server.${target#%}"
    mkdir -p "$run/state" "$run/ask" "$run/answer" || return 0
    find "$run" -type f -mtime +1 -exec rm -f {} + 2>/dev/null
    tab=$(printf '\t')
    row="$agent$tab$event$tab$pane$tab$(now)"
    case $event in
        PostToolUse) put "$run/state/$pane.tool" "T$tab$row" ;;
        *) put "$run/state/$pane.main" "E$tab$row$tab$payload" ;;
    esac
    [ "$event" = PermissionRequest ] || return 0
    # Only an explicitly updated hook may hold a request while the phone is offline.
    [ "$mode" = persistent ] || phone || return 0
    # A delayed notification must never answer a new hook that reused this PID.
    token=$(mktemp "$run/request.XXXXXXXXXX") || return 0
    id="$pane.hook-$$.${token##*.}"
    rm -f "$token"
    request="$run/ask/$id"
    answer="$run/answer/$id"
    trap 'rm -f "$request" "$answer"' EXIT
    trap 'exit 0' HUP INT TERM
    record=$(transcript "$payload")
    size=0
    if [ -f "$record" ]; then size=$(wc -c < "$record"); fi
    put "$request" "Q$tab$row$tab$id$tab$payload" || return 0
    tick=0
    while [ -f "$request" ]; do
        # Check the live request before consuming even an already delivered reply.
        if [ $((tick % 8)) -eq 0 ] || [ -f "$answer" ]; then
            [ "$PPID" -gt 1 ] && kill -0 "$PPID" 2>/dev/null || return 0
            [ "$mode" = persistent ] || phone || return 0
            case $(cat "$run/state/$pane.main" 2>/dev/null) in
                *"${tab}PermissionRequest$tab"*|*"${tab}Answered$tab"*) ;;
                *) return 0 ;;
            esac
            if [ -f "$record" ] && [ "$(wc -c < "$record")" -gt "$size" ] && settled "$record" "$payload" "$size"; then
                put "$run/state/$pane.main" "E$tab$agent${tab}Answered$tab$pane$tab$(now)$tab$payload"
                return 0
            fi
            # Refresh live files before either helper's age-based cleanup can sweep them.
            if [ $((tick % 240)) -eq 0 ]; then
                touch -c "$request" "$run/state/$pane.main"
            fi
            if [ -f "$answer" ]; then
                [ -s "$answer" ] || return 0  # explicitly handed back to the terminal
                put "$run/state/$pane.main" "E$tab$agent${tab}Answered$tab$pane$tab$(now)$tab$payload"
                cat "$answer"
                return 0
            fi
        fi
        tick=$((tick + 1))
        sleep 0.25 2>/dev/null || sleep 1
    done
}

# "H" is what Herdr says about a session's panes. It knows most agents and their state by itself. For the other panes,
# "I" gives the terminal and the program in front.
herdr_panes() {
    command -v herdr > /dev/null || return
    names=$(herdr_sessions) || { echo Y; return; }
    echo W
    for name in $names; do
        rows=$(herdr --session "$name" pane list 2>/dev/null) || continue
        printf 'H//:%s//:%s\n' "$name" "$(printf %s "$rows" | tr -d '\r\n')"
        printf '%s\n' "$rows" | each_pane | grep '"pane_id":' | grep -v '"agent":"' | while read -r row; do
            pane=$(value pane_id "$row")
            info=$(herdr --session "$name" pane process-info --pane "$pane" 2>/dev/null) || continue
            shell=$(value shell_pid "$info")
            [ -n "$shell" ] || continue
            printf 'I//:%s//:%s//:%s//:%s\n' "$name" "$pane" "$(ps -o tty= -p "$shell" | tr -d ' ')" "$(value name "$info")"
        done
    done
}

panes() {
    herdr_panes
    command -v tmux > /dev/null || echo X
    # No tmux value contains //: before the title, which comes last.
    LC_ALL=${LC_ALL:-C.UTF-8} tmux -u list-panes -a -F \
        'P//:#{pid}//:#{pane_id}//:#{session_name}//:#{pane_tty}//:#{pane_dead}//:#{pane_current_command}//:#{host}//:#{@shelly_agent}//:#{alternate_on}//:#{pane_current_path}//:#{pane_title}' 2>/dev/null
    # Lists programs, not output. Only the ones that Shelly asked for by name leave this machine.
    # Hermes may start as "python -c" with a page of code. Send its name instead: from that code, or from the
    # process name it gives itself. A gateway serves every terminal and isn't a session.
    # A "B" line says that a shell is running a script there, so it isn't waiting for a command.
    {
        ps -A -o tty,args 2>/dev/null
        echo //:
        ps -A -o tty,comm 2>/dev/null
    } | grep -v '^?' | awk -v wanted="$wanted" '
        BEGIN { n = split(wanted, w, " "); for (i = 1; i <= n; i++) if (w[i] ~ /^\//) part[w[i]] = 1; else name[w[i]] = 1 }
        function base(path) { sub(/^.*\//, "", path); return path }
        $0 == "//:" { names = 1; next }
        names { if ($2 == "hermes" && !gateway[$1]) print "A", $1, "hermes"; next }
        $2 ~ /(^|\/)([Pp]ython[0-9.]*|hermes)$/ && /hermes/ && (/ gateway( |$)/ || /.gateway., *.(run|start)/) { gateway[$1] = 1; next }
        $2 ~ /(^|\/)[Pp]ython[0-9.]*$/ && / -c / && /hermes_cli|hermes_bootstrap|hermes-agent/ { print "A", $1, "hermes"; next }
        {
            program = base($2); sub(/^-/, "", program)
            if (program in name) { print "A", $0; next }
            shell = program ~ /^(sh|bash|zsh|fish|dash|ash|ksh|tcsh|csh)$/
            if (shell && NF > 2 && $3 !~ /^-/) print "B", $1
            if (!shell && program !~ /^([Pp]ython[0-9.]*|node|nodejs|bun|deno)$/) next
            for (i = 3; i <= NF && $i ~ /^-/; i++) if (shell) next
            script = base($i); plain = script; sub(/\.[A-Za-z]+$/, "", plain)
            found = (script in name) || (plain in name) || /hermes_cli/
            for (p in part) if (index($i, p)) found = 1
            if (found) print "A", $0
        }' | cut -c1-240 | sort -u
}

# Agents run no hook when they are interrupted or fail, but their record shows it.
stopped() {
    for file in "$run"/state/*.main; do
        [ -f "$file" ] || continue
        row=$(cat "$file")
        IFS="$tab" read -r kind agent event pane at rest <<ROW
$row
ROW
        case $event in UserPromptSubmit|Answered|PermissionRequest) ;; *) continue ;; esac
        record=$(transcript "$row")
        [ -f "$record" ] || continue
        # Some shells compare whole seconds. After an answer, the same second still counts as later.
        case $event in
            Answered) [ ! "$file" -nt "$record" ] || continue ;;
            *) [ "$record" -nt "$file" ] || continue ;;
        esac
        case $(tail -n 8 "$record" | grep -e '"type":"user"' -e '"type":"assistant"' -e '"type":"event_msg"' | tail -n 1 | cut -c1-4000) in
            *'[Request interrupted by user'*|*'"isApiErrorMessage":true'*|*'"type":"turn_aborted"'*|*'"type":"task_complete"'*)
                put "$file" "E$tab$agent${tab}Stopped$tab$pane$tab$(now)$tab${row#*"$tab$at$tab"}" ;;
        esac
    done
}

# A killed hook cannot run its EXIT trap. Never offer its abandoned decision.
requests() {
    for file in "$run"/ask/*; do
        [ -f "$file" ] || continue
        case $file in
            *.tmp) continue ;;
            *.hook-[0-9]*.*)
                owner=${file%.*}
                owner=${owner##*.hook-}
                case $owner in ''|*[!0-9]*) continue ;; esac
                if ! kill -0 "$owner" 2>/dev/null; then
                    rm -f "$file" "$run/answer/${file##*/}"
                    continue
                fi ;;
        esac
        cat "$file"
    done
}

watch() {
    # Stop when the app goes away: writing the heartbeat then fails.
    trap 'exit 0' HUP INT TERM PIPE
    last= list= tick=0
    tab=$(printf '\t')
    while :; do
        [ $((tick % 3)) -eq 0 ] && list=$(panes)
        events=
        if [ -d "$run" ]; then
            put "$run/lease" "$(now)"
            [ $((tick % 2)) -ne 0 ] || stopped
            events=$(cat "$run"/state/*.main "$run"/state/*.tool 2>/dev/null; requests 2>/dev/null)
        fi
        next="$list
$events"
        if [ "$next" != "$last" ] || [ $tick -eq 0 ]; then
            printf '%s\n.\n' "$next" 2>/dev/null || exit 0
            last=$next
        elif [ $((tick % 5)) -eq 0 ]; then
            printf -- '-\n' 2>/dev/null || exit 0
        fi
        tick=$((tick + 1))
        sleep 1
    done
}

case $1 in
    hook) hook "$2" "$3" "$4" ;;
    watch) shift; wanted=$*; watch ;;
    *) echo "usage: agent.sh hook AGENT EVENT | watch NAMES" >&2; exit 2 ;;
esac
exit 0

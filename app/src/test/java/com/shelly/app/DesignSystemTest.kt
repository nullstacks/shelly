package com.shelly.app

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignSystemTest {
    @Test fun screenControlsUseTheSharedDesignSystem() {
        val root = File("src/main/java/com/shelly/app")
        assertTrue(root.isDirectory)
        val standard = Regex("""\b(TerminalPicker|AlertDialog|ModalBottomSheet|OutlinedTextField|TextField|FilterChip|Button|TextButton|OutlinedButton|IconButton|FilledTonalButton|Switch|Checkbox|Slider|SnackbarHost|LinearProgressIndicator|Toast\.makeText)\s*\(""")
        val menu = Regex("""\bDropdownMenu(Item)?\s*\(""")
        val shared = Regex("""\bfun\s+(HostSelector|ShellyHostPicker|HostChoices|ShellyTextPicker|ChoiceMenu|ShellyListRow|ShellyMenu|ShellySearchBar|ShellySection)\s*\(""")
        val violations = root.walkTopDown().filter { it.extension == "kt" }.flatMap { file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            if (path.startsWith("ui/design/")) emptySequence() else file.readLines().asSequence()
                .mapIndexedNotNull { number, line ->
                    if ((!path.startsWith("ui/components/") && shared.containsMatchIn(line)) ||
                        standard.containsMatchIn(line) || (path != "ui/components/Menus.kt" && menu.containsMatchIn(line)))
                        "$path line ${number + 1}" else null
                }
        }.toList()
        assertTrue(violations.joinToString(), violations.isEmpty())
    }
}

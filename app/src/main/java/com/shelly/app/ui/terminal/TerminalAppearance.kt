package com.shelly.app.ui.terminal

import android.content.res.AssetManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import org.json.JSONObject

internal enum class TerminalFont(val id: String, val label: String) {
    System("system", "System monospace"),
    SourceCodePro("sourcecodepro", "Source Code Pro"),
    JetBrainsMono("jetbrainsmono", "JetBrains Mono"),
    FiraCode("firacode", "Fira Code"),
    CascadiaCode("cascadiacode", "Cascadia Code");

    val file: String? get() = if (this == System) null else "fonts/$id.woff2"

    fun previewFamily(assets: AssetManager): FontFamily =
        file?.let { FontFamily(Font("terminal/$it", assets)) } ?: FontFamily.Monospace
}

internal fun terminalFont(id: String) = TerminalFont.entries.firstOrNull { it.id == id } ?: TerminalFont.System

private val colorKeys = listOf(
    "background", "foreground", "cursor", "selectionBackground",
    "black", "red", "green", "yellow", "blue", "magenta", "cyan", "white",
    "brightBlack", "brightRed", "brightGreen", "brightYellow", "brightBlue", "brightMagenta", "brightCyan", "brightWhite",
)

internal class TerminalPalette(val id: String, val label: String, colors: String) {
    private val values = colorKeys.zip(colors.split(' ')).toMap()
    val background = color("background")
    val foreground = color("foreground")
    val cursor = color("cursor")
    val green = values["green"]?.let { color("green") } ?: cursor
    val webTheme: String by lazy {
        JSONObject(values.mapValues { (_, hex) -> "#$hex" }).toString()
    }

    private fun color(key: String) = Color(0xff000000 or values.getValue(key).toLong(16))
}

internal fun terminalPalette(id: String) = terminalPalettes.firstOrNull { it.id == id } ?: terminalPalettes.first()

// Each row lists background, foreground, cursor, selection, then the standard and bright ANSI colors.
// Shared palettes are adapted from iTerm2-Color-Schemes. See terminal/color-schemes-LICENSE.
internal val terminalPalettes = listOf(
    TerminalPalette("Midnight", "Midnight", "10151d dfe9fa 8bd9ff 364557"),
    TerminalPalette("Paper", "Paper",
        "f8f5ed 242421 242421 e3ded0 242421 aa2538 27643c 825500 315b93 85447a 14636e 5e5b51 " +
            "62625d aa2538 27643c 825500 315b93 85447a 14636e 242421"),
    TerminalPalette("Dracula", "Dracula",
        "282a36 f8f8f2 bd93f9 44475a 21222c ff5555 50fa7b f1fa8c bd93f9 ff79c6 8be9fd f8f8f2 " +
            "6272a4 ff6e6e 69ff94 ffffa5 d6acff ff92df a4ffff ffffff"),
    TerminalPalette("Catppuccin Mocha", "Catppuccin Mocha",
        "1e1e2e cdd6f4 f5e0dc f5e0dc 45475a f38ba8 a6e3a1 f9e2af 89b4fa f5c2e7 94e2d5 bac2de " +
            "585b70 f7aec2 c2ecbf fcd682 aeccfc f398da b1eae1 a6adc8"),
    TerminalPalette("Catppuccin Latte", "Catppuccin Latte",
        "eff1f5 4c4f69 dc8a78 dc8a78 bcc0cc d20f39 40a02b df8e1d 1e66f5 ea76cb 179299 5c5f77 " +
            "acb0be e7103f 46b02f e49931 3878f6 ef95d7 19a1a8 6c6f85"),
    TerminalPalette("Tokyo Night", "Tokyo Night",
        "1a1b26 c0caf5 c0caf5 283457 15161e f7768e 9ece6a e0af68 7aa2f7 bb9af7 7dcfff a9b1d6 " +
            "414868 f7768e 9ece6a e0af68 7aa2f7 bb9af7 7dcfff c0caf5"),
    TerminalPalette("Tokyo Day", "Tokyo Day",
        "e1e2e7 3760bf 3760bf 99a7df e9e9ed f52a65 587539 8c6c3e 2e7de9 9854f1 007197 6172b0 " +
            "a1a6c5 f52a65 587539 8c6c3e 2e7de9 9854f1 007197 3760bf"),
    TerminalPalette("Nord Dark", "Nord Dark",
        "2e3440 d8dee9 eceff4 eceff4 3b4252 bf616a a3be8c ebcb8b 81a1c1 b48ead 88c0d0 e5e9f0 " +
            "596377 bf616a a3be8c ebcb8b 81a1c1 b48ead 8fbcbb eceff4"),
    TerminalPalette("Nord Light", "Nord Light",
        "e5e9f0 414858 7bb3c3 d8dee9 3b4252 bf616a 96b17f c5a565 81a1c1 b48ead 7bb3c3 a5abb6 " +
            "4c566a bf616a 96b17f c5a565 81a1c1 b48ead 82afae eceff4"),
    TerminalPalette("Gruvbox Dark", "Gruvbox Dark",
        "282828 ebdbb2 ebdbb2 665c54 282828 cc241d 98971a d79921 458588 b16286 689d6a a89984 " +
            "928374 fb4934 b8bb26 fabd2f 83a598 d3869b 8ec07c ebdbb2"),
    TerminalPalette("Gruvbox Light", "Gruvbox Light",
        "fbf1c7 3c3836 3c3836 d5c4a1 fbf1c7 cc241d 98971a d79921 458588 b16286 689d6a 7c6f64 " +
            "928374 9d0006 79740e b57614 076678 8f3f71 427b58 3c3836"),
    TerminalPalette("Solarized", "Solarized Dark",
        "002b36 93a1a1 2aa198 073642 073642 dc322f 859900 b58900 268bd2 d33682 2aa198 eee8d5 " +
            "335e69 cb4b16 586e75 657b83 839496 6c71c4 93a1a1 fdf6e3"),
    TerminalPalette("Solarized Light", "Solarized Light",
        "fdf6e3 657b83 657b83 eee8d5 073642 dc322f 859900 b58900 268bd2 d33682 2aa198 bbb5a2 " +
            "002b36 cb4b16 586e75 657b83 839496 6c71c4 93a1a1 fdf6e3"),
    TerminalPalette("Rosé Pine", "Rosé Pine",
        "191724 e0def4 e0def4 403d52 26233a eb6f92 31748f f6c177 9ccfd8 c4a7e7 ebbcba e0def4 " +
            "6e6a86 eb6f92 31748f f6c177 9ccfd8 c4a7e7 ebbcba e0def4"),
    TerminalPalette("Rosé Pine Dawn", "Rosé Pine Dawn",
        "faf4ed 575279 575279 dfdad9 f2e9e1 b4637a 286983 ea9d34 56949f 907aa9 d7827e 575279 " +
            "9893a5 b4637a 286983 ea9d34 56949f 907aa9 d7827e 575279"),
    TerminalPalette("Kanagawa Wave", "Kanagawa Wave",
        "1f1f28 dcd7ba dcd7ba dcd7ba 090618 c34043 76946a c0a36e 7e9cd8 957fb8 6a9589 c8c093 " +
            "727169 e82424 98bb6c e6c384 7fb4ca 938aa9 7aa89f dcd7ba"),
    TerminalPalette("Monokai", "Monokai",
        "272822 fdfff1 c0c1b5 57584f 272822 f92672 a6e22e e6db74 fd971f ae81ff 66d9ef fdfff1 " +
            "6e7066 f92672 a6e22e e6db74 fd971f ae81ff 66d9ef fdfff1"),
    TerminalPalette("Atom One Dark", "Atom One Dark",
        "21252b abb2bf 528bff 323844 21252b e06c75 98c379 e5c07b 61afef c678dd 56b6c2 abb2bf " +
            "767676 e06c75 98c379 e5c07b 61afef c678dd 56b6c2 abb2bf"),
)

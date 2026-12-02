package com.example.theme

enum class AppPalette(val label: String, val subtitle: String) {
    INDIGO("Indigo Blue", "Indigo & Emerald"),
    EMERALD("Emerald Green", "Emerald & Indigo"),
    PURPLE("Royal Purple", "Violet & Mint"),
    DARK_SLATE("Midnight Slate", "Deep Obsidian")
}

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark")
}

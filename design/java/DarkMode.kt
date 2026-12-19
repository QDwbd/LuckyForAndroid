package lucky.design.model

enum class DarkMode {
    Auto, ForceLight, ForceDark
}

enum class ThemeColor { Default, Purple, Blue, Green, Orange, Pink, Teal }

enum class FontSize(val factor: Float) {
    Small(0.9f), Standard(1.0f), Large(1.15f), ExtraLarge(1.3f)
}


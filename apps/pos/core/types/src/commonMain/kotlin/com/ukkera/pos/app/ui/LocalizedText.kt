package com.ukkera.pos.app.ui

/** Bilingual text contract shared by core contracts and UI formatters without coupling contracts to Compose. */
public interface LocalizedText {
    public val english: String
    public val arabic: String
}

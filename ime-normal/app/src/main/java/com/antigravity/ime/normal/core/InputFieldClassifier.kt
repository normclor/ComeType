package com.antigravity.ime.normal.core

import android.text.InputType

enum class FieldOverride {
    NONE,
    FORCE_MOZC_ENGLISH_PRIVATE,
    FORCE_MOZC_SYMBOL_NUMBER
}

/**
 * Inspects EditorInfo.inputType to enforce Mozc English (with suggestions/learning disabled)
 * on password fields, and the ?123 symbol/number layer on numeric/phone/datetime fields.
 */
object InputFieldClassifier {
    fun classify(inputType: Int): FieldOverride {
        val klass = inputType and InputType.TYPE_MASK_CLASS
        val variation = inputType and InputType.TYPE_MASK_VARIATION

        val isPassword = when (klass) {
            InputType.TYPE_CLASS_TEXT ->
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                    variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            InputType.TYPE_CLASS_NUMBER ->
                variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD
            else -> false
        }
        if (isPassword) return FieldOverride.FORCE_MOZC_ENGLISH_PRIVATE

        if (klass == InputType.TYPE_CLASS_NUMBER ||
            klass == InputType.TYPE_CLASS_PHONE ||
            klass == InputType.TYPE_CLASS_DATETIME
        ) {
            return FieldOverride.FORCE_MOZC_SYMBOL_NUMBER
        }

        return FieldOverride.NONE
    }
}

package com.qvault.autofill

import android.text.InputType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AutofillFieldClassifierTest {
    @Test
    fun `detects password and new-password via HTML autocomplete and input type`() {
        assertEquals(
            DetectedFieldType.PASSWORD,
            AutofillFieldClassifier.classify(
                autofillHints = null,
                htmlTag = "input",
                htmlType = "password",
                htmlAutocomplete = "current-password",
                htmlName = "pwd",
                inputType = 0,
                hintText = null,
                idEntry = null,
            ),
        )
        assertEquals(
            DetectedFieldType.NEW_PASSWORD,
            AutofillFieldClassifier.classify(
                autofillHints = null,
                htmlTag = "input",
                htmlType = "password",
                htmlAutocomplete = "new-password",
                htmlName = "new_pwd",
                inputType = 0,
                hintText = null,
                idEntry = null,
            ),
        )
    }

    @Test
    fun `detects native Android password and email input types`() {
        assertEquals(
            DetectedFieldType.PASSWORD,
            AutofillFieldClassifier.classify(
                autofillHints = null,
                htmlTag = null,
                htmlType = null,
                htmlAutocomplete = null,
                htmlName = null,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
                hintText = null,
                idEntry = null,
            ),
        )
        assertEquals(
            DetectedFieldType.EMAIL,
            AutofillFieldClassifier.classify(
                autofillHints = null,
                htmlTag = null,
                htmlType = null,
                htmlAutocomplete = null,
                htmlName = null,
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                hintText = null,
                idEntry = null,
            ),
        )
    }

    @Test
    fun `ignores search and OTP boxes`() {
        assertEquals(
            DetectedFieldType.NONE,
            AutofillFieldClassifier.classify(
                autofillHints = null,
                htmlTag = null,
                htmlType = null,
                htmlAutocomplete = null,
                htmlName = "search_query",
                inputType = InputType.TYPE_CLASS_TEXT,
                hintText = "Search passwords",
                idEntry = "search_bar",
            ),
        )
    }

    @Test
    fun `identifies major Android browsers to prevent cross-site package matching`() {
        assertTrue(AutofillFieldClassifier.isKnownBrowser("com.android.chrome"))
        assertTrue(AutofillFieldClassifier.isKnownBrowser("org.mozilla.firefox"))
        assertTrue(AutofillFieldClassifier.isKnownBrowser("com.brave.browser"))
        assertFalse(AutofillFieldClassifier.isKnownBrowser("com.example.bankingapp"))
    }
}

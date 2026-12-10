package com.qvault.autofill

import android.app.assist.AssistStructure
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import com.qvault.database.DomainNormalizer

enum class DetectedFieldType {
    USERNAME,
    EMAIL,
    PASSWORD,
    NEW_PASSWORD,
    NONE,
}

data class ParsedAutofillForm(
    val usernameId: AutofillId?,
    val usernameValue: String?,
    val passwordId: AutofillId?,
    val passwordValue: String?,
    val isNewPasswordForm: Boolean,
    val webDomain: String?,
    val webScheme: String?,
    val normalizedDomain: String?,
    val packageName: String?,
    val isBrowser: Boolean,
    val pageTitle: String?,
) {
    val hasFillableFields: Boolean
        get() = passwordId != null || usernameId != null

    val hasPasswordField: Boolean
        get() = passwordId != null

    val effectivePackageForMatching: String?
        get() = if (isBrowser) null else packageName

    val displayOrigin: String
        get() = normalizedDomain ?: webDomain ?: packageName ?: "Unknown App"
}

/**
 * Pure-Kotlin field and browser classification rules (unit-testable on JVM without Android runtime).
 */
object AutofillFieldClassifier {
    val KNOWN_BROWSER_PACKAGES = setOf(
        "com.android.chrome",
        "com.chrome.beta",
        "com.chrome.dev",
        "com.chrome.canary",
        "org.mozilla.firefox",
        "org.mozilla.firefox_beta",
        "org.mozilla.fenix",
        "com.brave.browser",
        "com.microsoft.emmx",
        "com.sec.android.app.sbrowser",
        "com.opera.browser",
        "com.opera.mini.native",
        "com.vivaldi.browser",
        "com.duckduckgo.mobile.android",
        "org.chromium.chrome",
    )

    fun isKnownBrowser(packageName: String?): Boolean =
        packageName != null && packageName.lowercase() in KNOWN_BROWSER_PACKAGES

    fun classify(
        autofillHints: Array<String>?,
        htmlTag: String?,
        htmlType: String?,
        htmlAutocomplete: String?,
        htmlName: String?,
        inputType: Int,
        hintText: String?,
        idEntry: String?,
    ): DetectedFieldType {
        // 1. Official Android autofill hints
        autofillHints?.forEach { raw ->
            when (raw.lowercase()) {
                View.AUTOFILL_HINT_PASSWORD, "current-password" -> return DetectedFieldType.PASSWORD
                "newpassword", "new-password" -> return DetectedFieldType.NEW_PASSWORD
                View.AUTOFILL_HINT_EMAIL_ADDRESS, "email" -> return DetectedFieldType.EMAIL
                View.AUTOFILL_HINT_USERNAME, "username" -> return DetectedFieldType.USERNAME
            }
        }

        // 2. HTML attributes from WebView / Chrome / Firefox
        if (htmlTag.equals("input", ignoreCase = true)) {
            val ac = htmlAutocomplete?.lowercase().orEmpty()
            when {
                ac.contains("new-password") -> return DetectedFieldType.NEW_PASSWORD
                ac.contains("current-password") -> return DetectedFieldType.PASSWORD
                ac.contains("username") -> return DetectedFieldType.USERNAME
                ac.contains("email") -> return DetectedFieldType.EMAIL
            }
            when (htmlType?.lowercase()) {
                "password" -> return DetectedFieldType.PASSWORD
                "email" -> return DetectedFieldType.EMAIL
            }
        }

        // 3. Android InputType variation flags
        val variation = inputType and InputType.TYPE_MASK_VARIATION
        val cls = inputType and InputType.TYPE_MASK_CLASS
        if (cls == InputType.TYPE_CLASS_TEXT) {
            if (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            ) {
                return DetectedFieldType.PASSWORD
            }
            if (variation == InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
            ) {
                return DetectedFieldType.EMAIL
            }
        } else if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) {
            return DetectedFieldType.PASSWORD
        }

        // 4. Conservative heuristic fallback on hint / idEntry / htmlName
        val combined = listOfNotNull(hintText, idEntry, htmlName)
            .joinToString(" ")
            .lowercase()

        if (combined.isBlank()) return DetectedFieldType.NONE
        if (combined.contains("search") || combined.contains("otp") || combined.contains("captcha")) {
            return DetectedFieldType.NONE
        }
        return when {
            combined.contains("new password") || combined.contains("confirm password") || combined.contains("create password") ->
                DetectedFieldType.NEW_PASSWORD
            combined.contains("password") || combined.contains("passphrase") || combined.contains("passwd") ->
                DetectedFieldType.PASSWORD
            combined.contains("e-mail") || combined.contains("email") ->
                DetectedFieldType.EMAIL
            combined.contains("username") || combined.contains("user name") || combined.contains("user_id") || combined.contains("login") ->
                DetectedFieldType.USERNAME
            else -> DetectedFieldType.NONE
        }
    }
}

/**
 * Traverses Android [AssistStructure] view nodes to extract fillable and saveable login fields.
 */
object AssistStructureParser {
    fun parse(structure: AssistStructure): ParsedAutofillForm {
        val packageName = structure.activityComponent?.packageName
        val isBrowser = AutofillFieldClassifier.isKnownBrowser(packageName)

        var usernameId: AutofillId? = null
        var usernameValue: String? = null
        var passwordId: AutofillId? = null
        var passwordValue: String? = null
        var isNewPasswordForm = false
        var webDomain: String? = null
        var webScheme: String? = null
        var pageTitle: String? = null

        fun visit(node: AssistStructure.ViewNode) {
            if (webDomain == null && !node.webDomain.isNullOrBlank()) {
                webDomain = node.webDomain
                webScheme = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    node.webScheme
                } else {
                    "https"
                }
            }
            if (pageTitle == null && !node.text.isNullOrBlank() && node.className?.contains("Title", ignoreCase = true) == true) {
                pageTitle = node.text?.toString()
            }

            val autofillId = node.autofillId
            if (autofillId != null && node.visibility == View.VISIBLE) {
                val htmlInfo = node.htmlInfo
                val attrs = htmlInfo?.attributes?.associate { it.first.lowercase() to it.second }.orEmpty()

                val fieldType = AutofillFieldClassifier.classify(
                    autofillHints = node.autofillHints,
                    htmlTag = htmlInfo?.tag,
                    htmlType = attrs["type"],
                    htmlAutocomplete = attrs["autocomplete"],
                    htmlName = attrs["name"] ?: attrs["id"],
                    inputType = node.inputType,
                    hintText = node.hint,
                    idEntry = node.idEntry,
                )

                val value = node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
                    ?: node.text?.toString()

                when (fieldType) {
                    DetectedFieldType.PASSWORD -> {
                        if (passwordId == null || !value.isNullOrEmpty()) {
                            passwordId = autofillId
                            passwordValue = value
                        }
                    }
                    DetectedFieldType.NEW_PASSWORD -> {
                        isNewPasswordForm = true
                        passwordId = autofillId
                        passwordValue = value
                    }
                    DetectedFieldType.EMAIL, DetectedFieldType.USERNAME -> {
                        if (usernameId == null || !value.isNullOrEmpty()) {
                            usernameId = autofillId
                            usernameValue = value
                        }
                    }
                    DetectedFieldType.NONE -> Unit
                }
            }

            for (i in 0 until node.childCount) {
                visit(node.getChildAt(i))
            }
        }

        for (w in 0 until structure.windowNodeCount) {
            val window = structure.getWindowNodeAt(w)
            if (pageTitle == null && !window.title.isNullOrBlank()) {
                pageTitle = window.title?.toString()
            }
            window.rootViewNode?.let { visit(it) }
        }

        val normalizedDomain = DomainNormalizer.normalize(webDomain)
        return ParsedAutofillForm(
            usernameId = usernameId,
            usernameValue = usernameValue,
            passwordId = passwordId,
            passwordValue = passwordValue,
            isNewPasswordForm = isNewPasswordForm,
            webDomain = webDomain,
            webScheme = webScheme,
            normalizedDomain = normalizedDomain,
            packageName = packageName,
            isBrowser = isBrowser,
            pageTitle = pageTitle,
        )
    }
}
